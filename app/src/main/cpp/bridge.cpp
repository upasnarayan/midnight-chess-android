#include <jni.h>
#include <memory>
#include <mutex>
#include <sstream>
#include <stdexcept>
#include <string>
#include "attacks.h"
#include "engine.h"
#include "position.h"
#include "uci.h"

namespace {
std::mutex engineMutex;
std::once_flag initialized;

std::unique_ptr<Stockfish::Engine>& engineInstance() {
    static std::unique_ptr<Stockfish::Engine> instance;
    return instance;
}

std::string text(JNIEnv* env, jstring value) {
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) throw std::runtime_error("Unable to read engine input");
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

void option(const std::string& name, const std::string& value) {
    std::istringstream input("name " + name + " value " + value);
    engineInstance()->get_options().setoption(input);
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_io_github_upasnarayan_midnightchess_NativeStockfish_search(
    JNIEnv* env, jobject, jstring directory, jstring history, jint skill,
    jboolean limitStrength, jint elo, jint time, jint depth) {
    try {
        std::lock_guard<std::mutex> guard(engineMutex);
        auto& engine = engineInstance();
        if (skill < 0 || skill > 20 || elo < 1320 || elo > 3190 ||
            time < 100 || time > 5000 || depth < 0 || depth > 64)
            throw std::invalid_argument("Invalid Stockfish search limits");
        std::call_once(initialized, [] {
            Stockfish::Attacks::init();
            Stockfish::Position::init();
        });
        if (!engine) {
            engine = std::make_unique<Stockfish::Engine>(
                Stockfish::path_from_utf8(text(env, directory) + "/stockfish"));
            option("Threads", "1");
            option("Hash", "16");
            engine->set_on_verify_network([](std::string_view) {});
            engine->set_on_start([] {});
            engine->set_on_iter([](const auto&) {});
            engine->set_on_update_no_moves([](const auto&) {});
        }
        option("Skill Level", std::to_string(skill));
        option("UCI_LimitStrength", limitStrength ? "true" : "false");
        option("UCI_Elo", std::to_string(elo));
        std::vector<std::string> moves;
        std::istringstream input(text(env, history));
        for (std::string move; input >> move;) moves.push_back(move);
        if (engine->set_position(Stockfish::StartFEN, moves).has_value())
            throw std::invalid_argument("Stockfish rejected the move history");
        std::string best;
        std::string score = "cp 0";
        int reached = 0;
        engine->set_on_update_full([&](const Stockfish::Engine::InfoFull& info) {
            if (info.multiPV == 1 && info.bound.empty()) {
                score = Stockfish::UCIEngine::format_score(info.score);
                reached = info.depth;
            }
        });
        engine->set_on_bestmove([&](std::string_view move, std::string_view) {
            best = move;
        });
        Stockfish::Search::LimitsType limits;
        limits.startTime = Stockfish::now();
        limits.movetime = time;
        limits.depth = depth;
        engine->go(limits);
        engine->wait_for_search_finished();
        engine->set_on_update_full([](const auto&) {});
        engine->set_on_bestmove([](std::string_view, std::string_view) {});
        if (best.empty() || best == "(none)" || best == "0000")
            throw std::runtime_error("Stockfish returned no legal move");
        const std::string result = best + "\n" + score + "\n" + std::to_string(reached);
        return env->NewStringUTF(result.c_str());
    } catch (const std::exception& error) {
        env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), error.what());
        return nullptr;
    }
}

