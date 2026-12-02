const $=id=>document.getElementById(id);
const labels={shorts:"Shorts Channel",main:"তথ্য দিগন্ত",archive:"তথ্য দিগন্ত আর্কাইভ"};
const state={videos:[],filter:"all",query:"",sort:"newest",shown:20,view:"home"};
function esc(s){return String(s||"").replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));}
function date(s){try{return new Date(s).toLocaleDateString("bn-BD",{year:"numeric",month:"short",day:"numeric"});}catch(e){return "";}}
async function load(){
  const grid=$("grid");
  grid.innerHTML='<p class="loading">ভিডিও লোড হচ্ছে...</p>';
  const base=new URL("./data/videos.json",document.baseURI);
  const urls=[base.href,new URL("/tathya-studio-2/data/videos.json",location.origin).href];
  let lastError;
  for(const url of [...new Set(urls)]){
    try{
      const response=await fetch(url,{cache:"no-store"});
      if(!response.ok)throw new Error("HTTP "+response.status);
      const data=await response.json();
      if(!Array.isArray(data.videos))throw new Error("Invalid video catalogue");
      state.videos=data.videos;
      const countIds={shorts:"shortCount",main:"mainCount",archive:"archiveCount"};
      Object.entries(countIds).forEach(([key,id])=>{const el=$(id);if(el)el.textContent=(data.counts?.[key]??state.videos.filter(v=>v.channel===key).length).toLocaleString("bn-BD");});
      $("totalCount").textContent=state.videos.length.toLocaleString("bn-BD");
      render();
      return;
    }catch(error){lastError=error;}
  }
  console.error("Video catalogue could not be loaded:",lastError);
  grid.innerHTML='<p class="loading">এই মুহূর্তে ভিডিওগুলো দেখানো যাচ্ছে না। একটু পর আবার চেষ্টা করুন।</p><button class="more" id="retryVideos">আবার চেষ্টা করুন</button>';
  $("retryVideos").addEventListener("click",load);
}
function filtered(){let a=state.videos.filter(v=>(state.filter==="all"||v.channel===state.filter)&&((v.title||"").toLowerCase().includes(state.query.toLowerCase())||(v.channelTitle||"").toLowerCase().includes(state.query.toLowerCase())));a.sort((x,y)=>state.sort==="title"?(x.title||"").localeCompare(y.title||""):state.sort==="oldest"?new Date(x.publishedAt)-new Date(y.publishedAt):new Date(y.publishedAt)-new Date(x.publishedAt));return a;}
function render(){const a=filtered();$("heading").textContent=state.query?"অনুসন্ধানের ফলাফল":state.filter==="shorts"?"Shorts":state.filter==="main"?"Documentaries":state.filter==="archive"?"Archive":"সর্বশেষ ভিডিও";document.querySelectorAll("[data-filter]").forEach(b=>b.classList.toggle("chosen",b.dataset.filter===state.filter));document.querySelectorAll("nav [data-view]").forEach(b=>b.classList.toggle("active",b.dataset.view===state.view));$("grid").innerHTML=a.length?a.slice(0,state.shown).map(v=>'<article class="video" data-id="'+esc(v.videoId)+'"><div class="thumb"><img loading="lazy" src="'+esc(v.thumbnail||("https://i.ytimg.com/vi/"+v.videoId+"/hqdefault.jpg"))+'" alt=""><span class="play">▶</span><span class="kind">'+(v.channel==="shorts"?"SHORTS":v.channel==="archive"?"ARCHIVE":"DOCUMENTARY")+'</span></div><div class="info"><h3>'+esc(v.title)+'</h3><p>'+esc(v.channelTitle||labels[v.channel]||"তথ্য দিগন্ত")+' · '+date(v.publishedAt)+'</p></div></article>').join(""):'<p class="loading">কোনো ভিডিও পাওয়া যায়নি।</p>';$("more").classList.toggle("hidden",a.length<=state.shown);document.querySelectorAll(".video").forEach(el=>el.addEventListener("click",()=>play(el.dataset.id)));}
function play(id){const v=state.videos.find(x=>x.videoId===id);if(!v)return;$("player").src="https://www.youtube-nocookie.com/embed/"+encodeURIComponent(id)+"?autoplay=1&rel=0";$("videoTitle").textContent=v.title;$("youtubeLink").href="https://youtube.com/watch?v="+encodeURIComponent(id);$("modal").classList.remove("hidden");}
function close(){$("modal").classList.add("hidden");$("player").src="";}
document.querySelectorAll("[data-view]").forEach(b=>b.addEventListener("click",()=>{state.view=b.dataset.view;state.filter=["shorts","main","archive"].includes(state.view)?state.view:"all";state.shown=20;render();$("library").scrollIntoView({behavior:"smooth"});}));
document.querySelectorAll("[data-filter]").forEach(b=>b.addEventListener("click",()=>{state.filter=b.dataset.filter;state.view="all";state.shown=20;render();}));
$("search").addEventListener("input",e=>{state.query=e.target.value;state.view="all";state.shown=20;render();});$("sort").addEventListener("change",e=>{state.sort=e.target.value;render();});$("more").addEventListener("click",()=>{state.shown+=20;render();});$("close").addEventListener("click",close);$("modal").addEventListener("click",e=>{if(e.target===$("modal"))close();});document.addEventListener("keydown",e=>{if(e.key==="Escape")close();});$("year").textContent=new Date().getFullYear();load();