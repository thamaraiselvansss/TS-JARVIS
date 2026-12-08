const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
  "Content-Type": "application/json; charset=utf-8",
};
function json(data, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: corsHeaders });
}
export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") return new Response(null, { headers: corsHeaders });
    if (request.method !== "POST") return json({ error: "Use POST." }, 405);
    if (!env.OPENAI_API_KEY) return json({ error: "Server AI key is not configured." }, 500);
    try {
      const body = await request.json();
      const message = typeof body.message === "string" ? body.message.trim() : "";
      if (!message) return json({ error: "Message is empty." }, 400);
      if (message.length > 4000) return json({ error: "Message is too long." }, 413);
      const history = Array.isArray(body.history) ? body.history.slice(-10) : [];
      const transcript = history
        .filter(item => item && ["user", "assistant"].includes(item.role) && typeof item.content === "string")
        .map(item => ({ role: item.role, content: item.content.slice(0, 4000) }));
      transcript.push({ role: "user", content: message });
      const response = await fetch("https://api.openai.com/v1/responses", {
        method: "POST",
        headers: { "Authorization": `Bearer ${env.OPENAI_API_KEY}`, "Content-Type": "application/json" },
        body: JSON.stringify({
          model: env.OPENAI_MODEL || "gpt-6.2-astra",
          store: false,
          instructions: "You are TS JARVIS, a helpful personal voice assistant. Address the user respectfully as Sir. Reply in the same language the user uses, especially natural Tamil when the user speaks Tamil. Be conversational, clear, and concise because your answer will be spoken aloud. Understand Tamil and English, including mixed Tamil-English. Use conversation history for follow-up questions. Never claim to have performed phone actions unless a connected tool actually did it.",
          input: transcript,
          max_output_tokens: 500
        })
      });
      const data = await response.json();
      if (!response.ok) return json({ error: data?.error?.message || "AI provider error." }, response.status);
      const answer = (data.output || [])
        .filter(item => item.type === "message")
        .flatMap(item => item.content || [])
        .filter(item => item.type === "output_text")
        .map(item => item.text || "")
        .join("\n").trim();
      if (!answer) return json({ error: "The AI returned no text." }, 502);
      return json({ reply: answer });
    } catch (error) {
      return json({ error: error?.message || "Unexpected server error." }, 500);
    }
  }
};
