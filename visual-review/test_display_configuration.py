import unittest
from record import display_configuration


class DisplayConfigurationTest(unittest.TestCase):
    def test_phone_landscape_rotates_portrait_display(self):
        for width, height in ((640, 360), (800, 360), (891, 411)):
            commands = display_configuration({
                "name": f"phone-landscape-{width}x{height}",
                "width": width, "height": height, "density": 320,
            })
            self.assertIn(("shell", "wm", "size", f"{height * 2}x{width * 2}"), commands)
            self.assertIn(("shell", "settings", "put", "system", "user_rotation", "1"), commands)
            self.assertEqual(("shell", "wm", "user-rotation", "lock", "1"), commands[-1])

    def test_portrait_and_tablet_keep_requested_display_orientation(self):
        for name, width, height, density in (
            ("phone-360x800", 360, 800, 320),
            ("tablet-800x1280", 800, 1280, 240),
            ("tablet-landscape-1280x800", 1280, 800, 240),
        ):
            commands = display_configuration({
                "name": name, "width": width, "height": height, "density": density,
            })
            self.assertIn(("shell", "wm", "size",
                           f"{round(width * density / 160)}x{round(height * density / 160)}"), commands)
            self.assertIn(("shell", "settings", "put", "system", "user_rotation", "0"), commands)
            self.assertEqual(("shell", "wm", "user-rotation", "lock", "0"), commands[-1])
