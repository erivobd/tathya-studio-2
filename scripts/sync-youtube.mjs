import fs from "node:fs/promises";
const API="https://www.googleapis.com/youtube/v3",key=process.env.YOUTUBE_API_KEY;
if(!key)throw Error("Missing YOUTUBE_API_KEY repository secret");
const channels=[{key:"shorts",id:"UCegIFYjCSHSyTWY_iNB7wag"},{key:"main",handle:"@tothyodigonto"},{key:"archive",handle:"@tothyodigonto_archive"}];
async function api(path,params){const u=new URL(API+"/"+path);for(const [k,v] of Object.entries({...params,key}))if(v!==undefined)u.searchParams.set(k,v);const r=await fetch(u);const d=await r.json();if(!r.ok)throw Error(d.error?.message||r.statusText);return d;}
async function getChannel(c){if(c.id)return c;const d=await api("channels",{part:"id",forHandle:c.handle});if(!d.items?.length)throw Error("Channel not found: "+c.handle);return {...c,id:d.items[0].id};}
async function uploads(c){const d=await api("channels",{part:"snippet,contentDetails",id:c.id});const item=d.items?.[0];if(!item)throw Error("Channel inaccessible: "+c.id);let token,ids=[];do{const p=await api("playlistItems",{part:"contentDetails",playlistId:item.contentDetails.relatedPlaylists.uploads,maxResults:50,pageToken:token});ids.push(...(p.items||[]).map(x=>x.contentDetails?.videoId).filter(Boolean));token=p.nextPageToken;}while(token);return {ids,title:item.snippet.title};}
const all=[],counts={};
for(const raw of channels){const c=await getChannel(raw),u=await uploads(c);counts[c.key]=u.ids.length;for(let i=0;i<u.ids.length;i+=50){const d=await api("videos",{part:"snippet,contentDetails",id:u.ids.slice(i,i+50).join(",")});for(const v of d.items||[]){const t=v.snippet.thumbnails||{};all.push({videoId:v.id,title:v.snippet.title,description:(v.snippet.description||"").slice(0,400),publishedAt:v.snippet.publishedAt,channel:c.key,channelTitle:u.title,thumbnail:t.maxres?.url||t.standard?.url||t.high?.url||t.medium?.url||t.default?.url,duration:v.contentDetails.duration});}}console.log(c.key+": "+u.ids.length);}
all.sort((a,b)=>new Date(b.publishedAt)-new Date(a.publishedAt));
await fs.writeFile("data/videos.json",JSON.stringify({updatedAt:new Date().toISOString(),total:all.length,counts,videos:all},null,2)+"\n");
console.log("Synced "+all.length+" public videos.");