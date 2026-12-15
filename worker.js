const MODEL = "@cf/google/gemma-4-26b-a4b-it";

const SYSTEM_PROMPT =
  "You are TS JARVIS, a helpful and friendly AI assistant. Follow the language instruction in the next system message exactly. Output only one language. Never provide a translation, bilingual version, duplicate explanation, or second-language summary unless the user explicitly asks for translation. Be clear, accurate, and concise. Do not claim to perform actions you cannot perform.";

export default {
  async fetch(request, env) {
    const corsHeaders = {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type"
    };

    const json = (data, status = 200) =>
      Response.json(data, { status, headers: corsHeaders });

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders });
    }

    if (request.method === "GET") {
      return json({
        success: true,
        status: "online",
        assistant: "TS JARVIS",
        model: MODEL
      });
    }

    if (request.method !== "POST") {
      return json({ success: false, error: "Method not allowed" }, 405);
    }

    try {
      if (!env.AI || typeof env.AI.run !== "function") {
        return json({
          success: false,
          error: "Cloudflare AI binding is missing. Check the Worker AI binding named AI."
        }, 503);
      }

      const body = await request.json();
      const incoming = Array.isArray(body.messages)
        ? body.messages
        : [{ role: "user", content: String(body.message || body.prompt || "") }];

      const messages = incoming
        .filter((item) =>
          item &&
          ["user", "assistant"].includes(item.role) &&
          typeof item.content === "string" &&
          item.content.trim()
        )
        .slice(-10)
        .map((item) => ({
          role: item.role,
          content: item.content.trim().slice(0, 4000)
        }));

      if (!messages.length || !messages.some((item) => item.role === "user")) {
        return json({ success: false, error: "Please send a message." }, 400);
      }

      const latestUserMessage = [...messages].reverse().find((item) => item.role === "user")?.content || "";
      const hasTamilScript = /[\\u0B80-\\u0BFF]/.test(latestUserMessage);
      const languageInstruction = hasTamilScript
        ? "LANGUAGE: Tamil only. Reply entirely in natural Tamil script. Keep unavoidable names, technical terms, and code as-is, but do not add English translations or repeat the answer in English."
        : "LANGUAGE: English only. Reply entirely in English. Do not add Tamil translations or repeat the answer in Tamil.";

      const result = await env.AI.run(MODEL, {
        messages: [
          { role: "system", content: SYSTEM_PROMPT },
          { role: "system", content: languageInstruction },
          ...messages
        ],
        max_completion_tokens: 700,
        chat_template_kwargs: { enable_thinking: false }
      });

      const reply =
        result?.choices?.[0]?.message?.content ??
        result?.response ??
        result?.output_text ??
        "";

      if (typeof reply !== "string" || !reply.trim()) {
        return json({
          success: false,
          error: "The AI service returned an empty response.",
          diagnostic: {
            model: MODEL,
            resultKeys: result && typeof result === "object"
              ? Object.keys(result)
              : []
          }
        }, 502);
      }

      return json({
        success: true,
        assistant: "TS JARVIS",
        reply: reply.trim(),
        message: reply.trim()
      });
    } catch (error) {
      return json({
        success: false,
        error: "JARVIS could not complete the AI request.",
        details: String(error?.message || error)
      }, 502);
    }
  }
};
