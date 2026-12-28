import {handle,validJob} from "./index.ts";
const job={task_id:"INV-001",target_name:"Atlas Ltd",country:"Japan",known_domain:"atlas.example",objective:"Legal name and registration",depth:1,max_depth:3,seen_urls:[],urls_to_check:["https://atlas.example/"],search_queries:['"Atlas Ltd" Japan Legal name and registration','"Atlas Ltd" Japan business registry public filings']};
Deno.test('rejects extra fields, private URLs, topic changes and excess depth',()=>{
 if(!validJob(job))throw Error("Valid job rejected");
 for(const x of [{depth:4},{urls_to_check:["http://localhost/a"]},{to:"other@example.org"},{objective:"Find a person"},{search_queries:["different"]}])if(validJob({...job,...x}))throw Error("Invalid job accepted");
});
Deno.test("no bearer token fails before contacting providers",async()=>{
 const r=await handle(new Request("https://example.org",{method:"POST"}));
 if(r.status!==401)throw Error();
});
