package com.course_aura_hub.quiz.dto;

import java.util.List;

/** Ungraded practice rounds: nothing is recorded and progress never changes. */
public final class QuizPracticeDtos {

    private QuizPracticeDtos() {
    }

    /**
     * @param poolSize       how many questions the quiz has, so a learner can ask for a longer round
     * @param revealsAnswers whether checking this round shows the correct answers (only once the quiz is passed)
     */
    public record Round(Integer lessonId, List<QuizResponse.Question> questions, int poolSize, boolean revealsAnswers) {
    }

    public record Result(int scorePercent, int correctCount, int totalCount, boolean revealsAnswers,
                         List<QuestionResult> questions) {
    }

    /** {@code correctOptionId} and {@code explanation} are null until the learner has passed the quiz. */
    public record QuestionResult(Integer questionId, Integer chosenOptionId, boolean correct, Integer correctOptionId,
                                 String explanation) {
    }
}
