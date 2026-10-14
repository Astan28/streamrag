package dev.streamrag.answer;

import java.util.List;

/** What the LLM returns. It never sees or produces times, only fragment numbers. */
record ModelAnswer(boolean answerable, String answer, List<Integer> citedFragments) {
}
