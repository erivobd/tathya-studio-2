# তথ্য দিগন্ত Shorts

তিনটি YouTube চ্যানেলের পাবলিক ভিডিও এক জায়গায় দেখার জন্য মোবাইল-ফ্রেন্ডলি ওয়েবসাইট।

## Channels
- Shorts: UCegIFYjCSHSyTWY_iNB7wag
- Main: @tothyodigonto
- Archive: @tothyodigonto_archive

## Setup
1. Repository public করতে হবে এবং Settings → Pages থেকে GitHub Actions নির্বাচন করতে হবে।
2. Settings → Secrets and variables → Actions-এ YOUTUBE_API_KEY নামে YouTube Data API v3 key যোগ করতে হবে।
3. Actions → Sync YouTube Videos → Run workflow চালাতে হবে।
4. প্রতি ৬ ঘণ্টায় ভিডিও তালিকা স্বয়ংক্রিয়ভাবে আপডেট হবে।

ভিডিও YouTube-এই থাকে এবং embedded player-এ চলে। API key কখনো public source code-এ রাখবে না।