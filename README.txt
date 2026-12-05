MyAdBlocker Android - GitHub দিয়ে APK বানানোর নিয়ম

1. github.com-এ ফ্রি অ্যাকাউন্টে লগইন করে "New repository" বানান।
2. zip Extract করুন। নতুন repository-তে "uploading an existing file" লিংকে গিয়ে
   ভেতরের সব ফাইল ও ফোল্ডার (.github ও app সহ) টেনে ছেড়ে "Commit changes" চাপুন।
3. "Actions" ট্যাবে "Build APK" শেষ হওয়া (সবুজ টিক) পর্যন্ত অপেক্ষা করুন।
4. সেই run খুলে নিচে "Artifacts" থেকে MyAdBlocker-apk ডাউনলোড করুন।
5. zip-এর ভেতরের app-debug.apk ফোনে নিয়ে ইনস্টল করুন
   ("Install unknown apps" অনুমতি দিতে হবে)।
6. অ্যাপে "Update filters", তারপর "Turn ON", VPN অনুমতিতে OK দিন।

.github ফোল্ডার আপলোড না হলে: "Add file" > "Create new file", নাম দিন
.github/workflows/build.yml এবং ফাইলের লেখা paste করে commit করুন।

Social block / Password
- "Social block / Password" বাটন থেকে সেট করুন।
- Password ভুলে গেলে অ্যাপের data clear বা uninstall করুন।
- ফোনের VPN সেটিং থেকে বা uninstall করে lock এড়ানো যায়।

নোট
- ফোনের "Private DNS" বন্ধ (Off) রাখুন। ব্রাউজারের "Secure DNS"-ও বন্ধ রাখুন।
- একসাথে অন্য VPN চালানো যাবে না।
- YouTube/Facebook-এর ভেতরের বিজ্ঞাপন ব্লক হবে না।
- Android 7.0 বা নতুন লাগবে।
- এটি debug APK। নতুন build ইনস্টল না হলে আগেরটি uninstall করুন।

