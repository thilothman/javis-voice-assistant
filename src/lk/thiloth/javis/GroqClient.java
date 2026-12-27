package lk.thiloth.javis;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;

/** Plain-Java client for the Groq OpenAI-compatible API (no Android imports, so it can be
 *  exercised on a desktop JVM as well as inside the app). */
public final class GroqClient {

    public static final String BASE = "https://api.groq.com/openai/v1";

    /** Hint for the recogniser: the names and words this app expects to hear. */
    public static final String WHISPER_PROMPT =
            "ஜேவிஸ், படி, பட்டி, அலாரம், நினைவூட்டல், வாட்ஸ்அப், கேமரா, யூடியூப், "
          + "திற, வை, அழை, அம்மா, தண்ணி குடி.";

    public static final class ApiException extends Exception {
        public final int status;
        public final String body;

        public ApiException(int status, String body) {
            super("HTTP " + status);
            this.status = status;
            this.body = body == null ? "" : body;
        }
    }

    private GroqClient() {
    }

    /** Sends the conversation and returns the assistant text. history items are {role, content}. */
    public static String chat(String apiKey, String model, String systemPrompt,
                              List<String[]> history, int maxTokens, String reasoningEffort)
            throws IOException, ApiException {
        JSONArray msgs = new JSONArray();
        if (systemPrompt != null && systemPrompt.length() > 0) {
            JSONObject sys = new JSONObject();
            try {
                sys.put("role", "system");
                sys.put("content", systemPrompt);
            } catch (Exception ignored) {
            }
            msgs.put(sys);
        }
        for (int i = 0; i < history.size(); i++) {
            String[] m = history.get(i);
            JSONObject o = new JSONObject();
            try {
                o.put("role", m[0]);
                o.put("content", m[1]);
            } catch (Exception ignored) {
            }
            msgs.put(o);
        }

        String resp;
        try {
            JSONObject req = new JSONObject();
            req.put("model", model);
            req.put("messages", msgs);
            req.put("temperature", 0.5);
            req.put("max_completion_tokens", maxTokens);
            req.put("stream", false);
            if (reasoningEffort != null) req.put("reasoning_effort", reasoningEffort);
            resp = post(apiKey, BASE + "/chat/completions", "application/json",
                    req.toString().getBytes("UTF-8"), 60000);
        } catch (org.json.JSONException e) {
            throw new IOException("request build failed: " + e);
        }

        try {
            JSONObject o = new JSONObject(resp);
            JSONArray choices = o.optJSONArray("choices");
            if (choices == null || choices.length() == 0) throw new ApiException(200, resp);
            JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
            String content = msg == null ? null : msg.optString("content", "");
            if (content == null || content.trim().length() == 0) throw new ApiException(200, resp);
            return content.trim();
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(200, resp);
        }
    }

    /** Uploads a WAV clip and returns the transcript. */
    public static String transcribe(String apiKey, byte[] wav, String filename, String language)
            throws IOException, ApiException {
        return transcribe(apiKey, wav, filename, language, null);
    }

    /** Same, with a hint prompt (names and words the recogniser should expect). */
    public static String transcribe(String apiKey, byte[] wav, String filename, String language,
                                    String prompt) throws IOException, ApiException {
        String boundary = "----Javis7f3a" + System.currentTimeMillis();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        field(out, boundary, "model", "whisper-large-v3");
        field(out, boundary, "language", language);
        field(out, boundary, "response_format", "json");
        field(out, boundary, "temperature", "0");
        if (prompt != null && prompt.length() > 0) field(out, boundary, "prompt", prompt);
        out.write(("--" + boundary + "\r\n").getBytes("UTF-8"));
        out.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n")
                .getBytes("UTF-8"));
        out.write("Content-Type: audio/wav\r\n\r\n".getBytes("UTF-8"));
        out.write(wav);
        out.write("\r\n".getBytes("UTF-8"));
        out.write(("--" + boundary + "--\r\n").getBytes("UTF-8"));

        String resp = post(apiKey, BASE + "/audio/transcriptions",
                "multipart/form-data; boundary=" + boundary, out.toByteArray(), 120000);
        try {
            return new JSONObject(resp).optString("text", "").trim();
        } catch (Exception e) {
            throw new ApiException(200, resp);
        }
    }

    /** Cheap credential check: lists the models. Throws ApiException(401) for a bad key. */
    public static void checkKey(String apiKey) throws IOException, ApiException {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + "/models").openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestMethod("GET");
        c.setRequestProperty("Authorization", "Bearer " + apiKey);
        c.setRequestProperty("Accept", "application/json");
        int code = c.getResponseCode();
        String text = read((code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream());
        c.disconnect();
        if (code < 200 || code >= 300) throw new ApiException(code, text);
    }

    private static void field(ByteArrayOutputStream out, String boundary, String name, String value)
            throws IOException {
        out.write(("--" + boundary + "\r\n").getBytes("UTF-8"));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes("UTF-8"));
        out.write(value.getBytes("UTF-8"));
        out.write("\r\n".getBytes("UTF-8"));
    }

    private static String post(String apiKey, String url, String contentType, byte[] body, int readTimeout)
            throws IOException, ApiException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(readTimeout);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Authorization", "Bearer " + apiKey);
        c.setRequestProperty("Content-Type", contentType);
        c.setRequestProperty("Accept", "application/json");
        c.setFixedLengthStreamingMode(body.length);
        OutputStream os = c.getOutputStream();
        os.write(body);
        os.flush();
        os.close();

        int code = c.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream();
        String text = read(is);
        c.disconnect();
        if (code < 200 || code >= 300) throw new ApiException(code, text);
        return text;
    }

    private static String read(InputStream is) throws IOException {
        if (is == null) return "";
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int n;
        while ((n = is.read(chunk)) > 0) buf.write(chunk, 0, n);
        is.close();
        return new String(buf.toByteArray(), "UTF-8");
    }
}
