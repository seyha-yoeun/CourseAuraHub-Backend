-- V0090: Answers in group and course chats. A reply can be marked as the answer to the message it quotes, by the
-- person who asked or by the conversation's staff/admins; one answer per question, marking another replaces it.

CREATE TABLE IF NOT EXISTS chat_answers (
    question_message_id integer PRIMARY KEY REFERENCES chat_messages(id) ON DELETE CASCADE,
    answer_message_id integer NOT NULL REFERENCES chat_messages(id) ON DELETE CASCADE,
    marked_by uuid REFERENCES users(id) ON DELETE SET NULL,
    marked_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_chat_answers_answer ON chat_answers(answer_message_id);
