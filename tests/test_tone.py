import unittest

from pydantic import ValidationError

from dexter.providers.openai_compatible import CHAT_STYLE, build_system_prompt
from dexter.schemas import ChatRequest


class ChatToneTests(unittest.TestCase):
    def test_everyday_tone_keeps_default_personality(self):
        self.assertEqual(build_system_prompt("everyday"), CHAT_STYLE)

    def test_polished_tone_overrides_swearing_and_crude_humour(self):
        prompt = build_system_prompt("polished")
        self.assertIn("do not use profanity", prompt)
        self.assertIn("This tone override takes priority", prompt)
        self.assertIn("warm, friendly, witty", prompt)

    def test_chat_request_defaults_to_everyday_tone(self):
        request = ChatRequest(message="Hello")
        self.assertEqual(request.tone, "everyday")

    def test_chat_request_accepts_polished_tone(self):
        request = ChatRequest(message="Hello", tone="polished")
        self.assertEqual(request.tone, "polished")

    def test_chat_request_rejects_unknown_tone(self):
        with self.assertRaises(ValidationError):
            ChatRequest(message="Hello", tone="anything")


if __name__ == "__main__":
    unittest.main()
