package lk.thiloth.javis;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/** The only part that needs the internet: an open question answered by the AI. */
public final class Engine {

    public static final String SYSTEM_PROMPT =
            "You are 'buddy', Thiloth's personal voice assistant on his Android phone. "
          + "Always answer in English, in a spoken style: short, natural sentences, one or two "
          + "sentences, no markdown, no bullet points, no emoji, numbers written as words. "
          + "Never reply in Tamil script, even if he speaks Tamil - understand it and answer in "
          + "English. You do not know live information (weather, news, prices, scores); say you "
          + "don't know instead of guessing. You cannot spend money, send messages or delete "
          + "anything, and you say so plainly if asked.";

    public static final String FALLBACK =
            "Sorry, I could not get an answer just now. Please try again.";

    private Engine() {
    }

    /** Answers an open question. Throws when there is no connection. */
    public static String reply(Context ctx, String question) throws Exception {
        List<String[]> history = new ArrayList<String[]>(Store.history(ctx));
        if (history.size() > 10) history = history.subList(history.size() - 10, history.size());
        String answer = GroqClient.chat(Store.apiKey(ctx), "openai/gpt-oss-120b", SYSTEM_PROMPT,
                history, 700, "medium");
        if (answer == null || answer.trim().length() == 0) answer = FALLBACK;
        Store.addHistory(ctx, "assistant", answer);
        return answer;
    }

    public static final class WebAnswer {
        public String spoken;
        public String sources;
    }

    private static final String SEARCH_PROMPT =
            "You answer from web search results. Use ONLY the results given below - never invent "
          + "facts, names, numbers or dates. Answer in English in one or two spoken sentences. "
          + "If the results do not contain the answer, say plainly that you could not find it. "
          + "No markdown, no lists, no emoji.";

    /** Answers a "search it and tell me" question from the snippets, with the sources kept. */
    public static WebAnswer webAnswer(String question, List<Search.Hit> hits) throws Exception {
        StringBuilder ctx = new StringBuilder();
        for (int i = 0; i < hits.size() && i < 5; i++) {
            Search.Hit h = hits.get(i);
            ctx.append(i + 1).append(". ").append(h.title).append(" — ").append(h.snippet)
               .append(" (").append(h.url).append(")\n");
        }
        List<String[]> msgs = new ArrayList<String[]>();
        msgs.add(new String[]{"user", "Question: " + question + "\n\nSearch results:\n" + ctx});
        String answer = GroqClient.chat(Keys.GROQ, "openai/gpt-oss-120b", SEARCH_PROMPT,
                msgs, 500, "medium");
        WebAnswer w = new WebAnswer();
        w.spoken = answer == null || answer.trim().length() == 0
                ? "I could not find a clear answer for that." : answer.trim();
        StringBuilder src = new StringBuilder("Sources:\n");
        for (int i = 0; i < hits.size() && i < 3; i++) {
            src.append("• ").append(hits.get(i).title).append("\n  ").append(hits.get(i).url).append("\n");
        }
        w.sources = src.toString();
        return w;
    }

    public static String offlineLine() {
        return "That one needs the internet. Opening apps, alarms, reminders, YouTube search, "
             + "calls and the time still work offline.";
    }
}
