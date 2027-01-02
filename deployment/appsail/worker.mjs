// AppSail runs Spring MVC, account authorization, CSRF and domain logic.
// The browser never receives the server credential or the database object.
const origin='https://appsail.invalid';
const database='invictus/checkpoint-v1.zip';
const cookies=/^(JSESSIONID|ZD_CSRF_TOKEN|zalb_[a-z0-9]+)=/i;
const privateHeaders={'Cache-Control':'private, no-store','X-Content-Type-Options':'nosniff'};
const no=(status)=>new Response(null,{status,headers:privateHeaders});
const startupDelays=[350,700,1400,2400];
const unavailable=()=>new Response('Invictus is temporarily unavailable. Please try again shortly.',
 {status:503,headers:{...privateHeaders,'Retry-After':'5','Content-Type':'text/plain; charset=utf-8'}});

async function state(request,env) {
 const auth=request.headers.get('x-invictus-storage');
 if(!auth||auth.length!==64||!env.INVICTUS_GATEWAY)return no(404);
 const hash=value=>crypto.subtle.digest('SHA-256',new TextEncoder().encode(value));
 const [sent,secret]=await Promise.all([hash(auth),hash(env.INVICTUS_GATEWAY)]);
 if(!new Uint8Array(sent).every((b,i)=>b===new Uint8Array(secret)[i]))return no(404);
 const bucket=env.BUCKET;
 if(request.method==='GET'){
  const file=await bucket.get(database);
  if(!file)return no(404);
  return new Response(file.body,{headers:{...privateHeaders,'Content-Type':'application/octet-stream',
   'Content-Length':String(file.size),'X-Invictus-Version':file.etag}});
 }
 if(request.method!=='PUT')return no(405);
 const base=request.headers.get('x-invictus-version')||'';
 const length=Number(request.headers.get('content-length'));
 if(!request.body||length<1||length>64*1024*1024||!Number.isSafeInteger(length))return no(413);
 if(!/^(empty|[a-zA-Z0-9-]{8,100})$/.test(base))return no(400);
 if(base==='empty'&&env.INVICTUS_INITIALIZE_EMPTY!=='1')return no(412);
 const onlyIf=new Headers(base==='empty'?{'If-None-Match':'*'}:{'If-Match':'"'+base+'"'});
 const next=await bucket.put(database,request.body,{onlyIf});
 if(!next)return no(412);
 return new Response(null,{status:200,headers:{...privateHeaders,'X-Invictus-Version':next.etag}});
}

const types={js:'text/javascript; charset=utf-8',css:'text/css; charset=utf-8',svg:'image/svg+xml',txt:'text/plain; charset=utf-8',
 woff2:'font/woff2',jpg:'image/jpeg',png:'image/png',webp:'image/webp'};
function asset(path,method){
 if(!['GET','HEAD'].includes(method))return no(405);
 const ext=path.split('.').pop();
 const binary=['woff2','jpg','png','webp'].includes(ext);
 const data=binary?Uint8Array.from(atob(assets[path]),c=>c.charCodeAt(0)):assets[path];
 const cache=path.startsWith('/invictus-ui/assets/')?'public, max-age=31536000, immutable':'public, max-age=0, must-revalidate';
 return new Response(method==='HEAD'?null:data,{headers:{'Content-Type':types[ext]||'application/octet-stream',
  'Cache-Control':cache,'X-Content-Type-Options':'nosniff'}});
}

export default {
 async fetch(request,env){
  const url=new URL(request.url),path=url.pathname;
  if(path==='/_invictus/state')return state(request,env);
  if(Object.hasOwn(assets,path))return asset(path,request.method);
  if(!['GET','HEAD','POST'].includes(request.method))return no(405);
  if(!env.INVICTUS_GATEWAY||!env.BUCKET)return no(503);
  const target=new URL(origin);
  target.pathname=path;
  target.search=url.search;
  const headers=new Headers();
  for(const key of ['accept','accept-language','content-type','range','x-csrf-token','x-invictus-form']){
    const value=request.headers.get(key);if(value)headers.set(key,value);
  }
  if(path==='/explore/api/events'&&request.headers.has('authorization'))
    headers.set('authorization',request.headers.get('authorization'));
  const jar=(request.headers.get('cookie')||'').split(';').map(s=>s.trim()).filter(s=>cookies.test(s));
  if(jar.length)headers.set('cookie',jar.join('; '));
  headers.set('X-Invictus-Gateway',env.INVICTUS_GATEWAY);
  let res,attempt=0;
  try{
   for(;;){
    // Require an existing checkpoint outside the explicit first-run window.
    const head=await env.BUCKET.head(database);
    if(!head?.etag&&env.INVICTUS_INITIALIZE_EMPTY!=='1')return unavailable();
    headers.set('X-Invictus-Version',head?.etag||'empty');
    res=await fetch(target,{method:request.method,headers,body:request.body,redirect:'manual'});
    // Tomcat can be listening before Spring publishes ApplicationReadyEvent.
    // Storage failures have Retry-After. Never replay a write or a failed checkpoint.
    if(res.status!==503||res.headers.get('x-invictus-backend')!=='appsail'
       ||res.headers.has('retry-after')||request.method==='POST')break;
    await res.body?.cancel();
    if(attempt===startupDelays.length)return unavailable();
    await new Promise(resolve=>setTimeout(resolve,startupDelays[attempt++]));
   }
  }catch{
   return unavailable();
  }
  const out=new Headers(res.headers);
  out.set('X-Invictus-Startup-Retries',String(attempt));
  for(const name of ['set-cookie','x-invictus-storage','x-invictus-gateway','x-invictus-version'])out.delete(name);
  for(const c of res.headers.getSetCookie())if(cookies.test(c))out.append('set-cookie',c.replace(/;\s*domain=[^;]*/ig,''));
  const location=out.get('location');
  if(location){
    const dest=new URL(location,target);
    if(dest.hostname===target.hostname||dest.hostname==='127.0.0.1'||dest.hostname==='localhost'){
      out.set('location',url.origin+dest.pathname+dest.search+dest.hash);
    }
  }
  out.set('Cache-Control','private, no-store');
  let body=res.body;
  if(request.method!=='HEAD'&&out.get('content-type')?.includes('text/html')){
   body=(await res.text()).replace('<head>', '<head><meta property="og:title" content="Invictus | Explore, practise and compete"><meta property="og:description" content="Find opportunities, join events and build your team."><meta property="og:image" content="https://site.invalid/invictus-preview.jpg"><meta name="twitter:card" content="summary_large_image">');
   out.delete('content-length');out.delete('content-encoding');out.delete('etag');
  }
  return new Response(body,{status:res.status,headers:out});
 }
};
