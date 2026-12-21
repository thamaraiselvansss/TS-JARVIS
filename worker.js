const MODEL = "@cf/google/gemma-4-26b-a4b-it";

const SYSTEM_PROMPT =
  "You are TS JARVIS, a helpful and friendly AI assistant. First identify the language the user is actually speaking, not merely the alphabet used. Tamil may arrive transliterated in Latin letters (Romanized Tamil), for example: \"Un peyar enna?\", \"Enakku udhavi venum\", or \"Naan Tamil-la pesuren\". Treat clear Romanized Tamil as Tamil and reply entirely in natural Tamil using Tamil script. If the user writes or speaks English, reply entirely in English. If the message is genuinely ambiguous, ask a short clarification instead of guessing. Never mix Tamil and English in one answer unless the user explicitly requests a translation or bilingual response. Be clear, accurate, and concise. Do not claim to perform actions you cannot perform.";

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

      const result = await env.AI.run(MODEL, {
        messages: [
          { role: "system", content: SYSTEM_PROMPT },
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
