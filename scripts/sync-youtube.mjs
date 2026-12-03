import fs from "node:fs/promises";

const API = "https://www.googleapis.com/youtube/v3";
const key = process.env.YOUTUBE_API_KEY;
if (!key) throw new Error("Missing YOUTUBE_API_KEY repository secret");

const channels = [
  { key: "shorts", id: "UCegIFYjCSHSyTWY_iNB7wag" },
  { key: "main", handle: "@tothyodigonto" },
  { key: "archive", handle: "@tothyodigonto_archive" }
];

async function api(path, params) {
  const url = new URL(API + "/" + path);
  for (const [name, value] of Object.entries({ ...params, key })) {
    if (value !== undefined) url.searchParams.set(name, value);
  }
  const response = await fetch(url);
  const data = await response.json();
  if (!response.ok) throw new Error(data.error?.message || response.statusText);
  return data;
}

async function resolveChannel(channel) {
  if (channel.id) return channel;
  const data = await api("channels", { part: "id", forHandle: channel.handle });
  if (!data.items?.length) throw new Error("Channel not found: " + channel.handle);
  return { ...channel, id: data.items[0].id };
}

async function latestUploads(channel) {
  const data = await api("channels", { part: "snippet,contentDetails", id: channel.id });
  const item = data.items?.[0];
  if (!item) throw new Error("Channel inaccessible: " + channel.id);
  const playlistId = item.contentDetails.relatedPlaylists.uploads;
  const page = await api("playlistItems", {
    part: "contentDetails",
    playlistId,
    maxResults: 50
  });
  return {
    ids: (page.items || []).map(entry => entry.contentDetails?.videoId).filter(Boolean),
    title: item.snippet.title
  };
}

let previous = { videos: [] };
try {
  previous = JSON.parse(await fs.readFile("data/videos.json", "utf8"));
} catch {}
const catalogue = new Map((previous.videos || []).map(video => [video.videoId, video]));

for (const raw of channels) {
  const channel = await resolveChannel(raw);
  const upload = await latestUploads(channel);
  for (let i = 0; i < upload.ids.length; i += 50) {
    const data = await api("videos", {
      part: "snippet,contentDetails",
      id: upload.ids.slice(i, i + 50).join(",")
    });
    for (const video of data.items || []) {
      const thumbs = video.snippet.thumbnails || {};
      catalogue.set(video.id, {
        videoId: video.id,
        title: video.snippet.title,
        description: (video.snippet.description || "").slice(0, 400),
        publishedAt: video.snippet.publishedAt,
        channel: channel.key,
        channelTitle: upload.title,
        thumbnail: thumbs.maxres?.url || thumbs.standard?.url || thumbs.high?.url || thumbs.medium?.url || thumbs.default?.url,
        duration: video.contentDetails.duration
      });
    }
  }
  console.log(channel.key + ": checked latest " + upload.ids.length + " uploads");
}

const all = [...catalogue.values()].sort((a, b) => new Date(b.publishedAt) - new Date(a.publishedAt));
const counts = {
  shorts: all.filter(video => video.channel === "shorts").length,
  main: all.filter(video => video.channel === "main").length,
  archive: all.filter(video => video.channel === "archive").length
};
await fs.mkdir("data", { recursive: true });
await fs.writeFile(
  "data/videos.json",
  JSON.stringify({ updatedAt: new Date().toISOString(), total: all.length, counts, videos: all }, null, 2) + "\n"
);
console.log("Catalogue updated: " + all.length + " videos.");
