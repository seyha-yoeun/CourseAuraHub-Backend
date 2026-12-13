package com.course_aura_hub.quiz.service;

import com.course_aura_hub.quiz.dto.QuizAdminRequest;
import com.course_aura_hub.quiz.dto.QuizAdminResponse;
import com.course_aura_hub.quiz.dto.QuizAttemptGrantRequest;
import com.course_aura_hub.quiz.dto.QuizAttemptGrantResponse;
import com.course_aura_hub.quiz.dto.QuizPracticeDtos;
import com.course_aura_hub.quiz.dto.QuizResponse;
import com.course_aura_hub.quiz.dto.QuizResultResponse;

import java.util.Map;
import java.util.UUID;

public interface QuizService {

    /** The quiz without its answers, for an enrolled learner. */
    QuizResponse findForLearner(String email, Integer lessonId);

    /** Grades an attempt on the server. Passing completes the lesson, which can earn the certificate. */
    QuizResultResponse submit(String email, Integer lessonId, Map<Integer, Integer> answers);

    QuizAdminResponse findForAdmin(Integer lessonId);

    /** Replaces the questions. Past attempts and passes are kept. */
    QuizAdminResponse save(Integer lessonId, QuizAdminRequest request);

    /**
     * Starts an attempt of a timed, pooled or shuffled quiz, or returns the one in progress. Other quizzes need
     * no start and just return the quiz.
     */
    QuizResponse start(String email, Integer lessonId);

    /**
     * A practice round: questions drawn at random from the quiz, options shuffled. Allowed by the quiz's practice
     * setting, never during a graded attempt in progress, and it records nothing.
     *
     * @param count questions wanted; null uses the quiz's questions per attempt, or all of them
     */
    QuizPracticeDtos.Round practiceRound(String email, Integer lessonId, Integer count);

    /** Checks a practice round's answers. Correct answers and explanations show only once the quiz is passed. */
    QuizPracticeDtos.Result checkPractice(String email, Integer lessonId, Map<Integer, Integer> answers);

    /** Adds attempts for one enrolled learner beyond the quiz's limit. */
    QuizAttemptGrantResponse grantAttempts(Integer lessonId, QuizAttemptGrantRequest request, UUID grantedBy);
}
