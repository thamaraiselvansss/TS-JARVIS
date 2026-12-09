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
        status: "online",
        assistant: "TS JARVIS",
        service: "Cloudflare Workers AI"
      });
    }

    if (request.method !== "POST") {
      return json({ error: "Method not allowed" }, 405);
    }

    try {
      const body = await request.json();
      const incoming = Array.isArray(body.messages)
        ? body.messages
        : [{ role: "user", content: String(body.message || body.prompt || "") }];

      const messages = incoming
        .filter((item) =>
          item &&
          ["user", "assistant"].includes(item.role) &&
          typeof item.content === "string"
        )
        .slice(-10)
        .map((item) => ({
          role: item.role,
          content: item.content.slice(0, 4000)
        }));

      if (!messages.length || !messages.some((item) => item.role === "user")) {
        return json({ error: "Please send a message." }, 400);
      }

      const result = await env.AI.run("@cf/meta/llama-3.1-8b-instruct", {
        messages: [
          {
            role: "system",
            content: "You are TS JARVIS, a helpful and friendly AI assistant. Reply in the language the user uses, including Tamil or English. Be clear, accurate, and concise. Do not claim to perform actions you cannot perform."
          },
          ...messages
        ],
        max_tokens: 700
      });

      const reply = result?.response;
      if (typeof reply !== "string" || !reply.trim()) {
        return json({ error: "The AI service returned an empty response." }, 502);
      }

      return json({
        success: true,
        assistant: "TS JARVIS",
        reply
      });
    } catch (error) {
      return json({
        success: false,
        error: "JARVIS could not complete the AI request.",
        details: String(error?.message || error)
      }, 500);
    }
  }
};
