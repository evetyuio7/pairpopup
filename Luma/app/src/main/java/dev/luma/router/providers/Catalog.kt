package dev.luma.router.providers

import dev.luma.router.data.*
import dev.luma.router.domain.Route

data class Provider(val id:String,val name:String,val color:Long,val models:List<String>,
    val docs:String,val priority:Int,val method:String="Official connection unavailable in this edition",
    val vision:Boolean=false,val files:Boolean=false,val tools:Boolean=false,val streaming:Boolean=true) {
    val icon get()=name.take(1)
    val active get()=id in listOf("device","lan","lab")
}
object Catalog {
    val all = listOf(
        Provider("device","On device",0xFF63E2C4,listOf(),"https://github.com/google-ai-edge/LiteRT-LM",0,"Import a LiteRT-LM model",true,true),
        Provider("lan","Private server",0xFF98B8FF,listOf(),"https://github.com/ggml-org/llama.cpp",1,"Custom OpenAI-compatible · private HTTPS only",true,true),
        Provider("lab","Simulator",0xFFFFB675,listOf("Prism","Swift"),"",2,"No key · simulated replies",false,true),
        Provider("openai","OpenAI ChatGPT",0xFF49C5AC,listOf("gpt-4.1-mini","gpt-4o"),"https://openai.com/policies/terms-of-use/",3,vision=true,files=true,tools=true),
        Provider("claude","Anthropic Claude",0xFFED9875,listOf("claude-sonnet-4-5"),"https://www.anthropic.com/legal",4,vision=true,files=true,tools=true),
        Provider("gemini","Google Gemini",0xFF81A3FF,listOf("gemini-2.5-flash"),"https://ai.google.dev/gemini-api/terms",5,vision=true,files=true,tools=true),
        Provider("grok","xAI Grok",0xFFE3E6F0,listOf("grok-4"),"https://x.ai/legal",6,vision=true,tools=true),
        Provider("meta","Meta AI",0xFF76A1FD,listOf("Llama 4 Scout"),"https://www.meta.ai/",7,vision=true,tools=true),
        Provider("deepseek","DeepSeek",0xFF728FFF,listOf("deepseek-chat"),"https://api-docs.deepseek.com/",8,tools=true),
        Provider("mistral","Mistral",0xFFFFB041,listOf("mistral-large-latest"),"https://docs.mistral.ai/",9,tools=true),
        Provider("perplexity","Perplexity",0xFF72D8E2,listOf("sonar"),"https://docs.perplexity.ai/",10),
        Provider("cohere","Cohere",0xFFEAA8B6,listOf("command-a-03-2025"),"https://docs.cohere.com/",11,tools=true),
        Provider("openrouter","OpenRouter",0xFFC5A7FC,listOf("openrouter/auto"),"https://openrouter.ai/terms",12,vision=true,tools=true)
    )
    operator fun get(id:String) = all.first { it.id==id }
    fun routes(links:List<Link>,models:List<Model>,prefs:Options):List<Route> {
        val order=prefs.order()
        return links.flatMap { l ->
            val p=get(l.provider)
            models.filter { it.provider==l.provider && it.enabled && p.active }.map { m ->
                val id="${l.id}/${m.id}"
                val rank=order.indexOf(id).takeIf { it>=0 } ?: (10000 + p.priority*1000 + l.slot*100 + m.rank)
                Route(id,l.id,p.id,"${p.name} · ${m.name} · Account ${l.slot}",l.plan,rank,m.quality,m.speed,m.cost,
                    m.context,m.vision && p.vision,p.files,p.tools,p.streaming,l.used,l.cap,l.threshold,l.resetAt(),l.blocked,true,l.problem)
            }
        }.sortedBy { it.priority }
    }
}
