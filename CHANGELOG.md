# ASTG 3.1

New
- Shorts: a full-screen vertical swipe feed (Shorts chip on Home), save, share, mute, tap to pause
- For you: videos picked from what you watched, saved and subscribed to (all on your phone)
- Material 3 look: new colour scheme, rounder shapes, smooth screen and list animations
- Material You option in Settings (use your phone's colours, Android 12+)

Improved (AI)
- Tries several subtitle tracks, reads one more subtitle format (json3)
- When a video has no subtitles it uses the title and the description chapters
- Shows what the AI used, and tap-to-retry when something fails

# ASTG 3.0 - AI Video Brain

New
- AI button on every video: Summary, Chapters, Ask the video, Learn (notes and quiz)
- Works on your phone from the video's subtitles: no cloud, no account, no paid API
- Assistant labels in English, Urdu and Punjabi; understands Urdu and Punjabi subtitles
- Tap any AI result to jump the video to that moment
- AI engine tested with 45 automatic tests (English, Urdu, Punjabi, VTT, SRT, TTML, YouTube xml)

Limits
- The AI needs subtitles (hand-made or automatic). Videos without subtitles cannot be analysed
- It is statistical and extractive (TF-IDF, BM25), not a generative chat model

# ASTG 2.2

Fixed (2.2)
- A compile error in the playback service (found by checking the code with a Java compiler)
- Everything from 2.1 and 2.0 is included

# ASTG 2.1

New (2.1)
- Modern Media3 player: lock-screen and notification controls, headset and Bluetooth buttons
- Double tap the left or right side of the video to go back or forward 10 seconds
- Continues a video from where you stopped
- Subtitle button inside the player

New (2.0)
- Settings tab: autoplay, data saver, default quality, pop-up (picture-in-picture), clear history
- About: version, check for updates, developer credit, license
- Subtitles (choose a language in the video page)
- Next video button, autoplay when a video ends, sleep timer
- Picture-in-picture pop-up player
- Open YouTube links with ASTG, and share links to ASTG
- Scroll to the end of Home and Search to load more videos
- Downloads tab with a parallel, resumable download manager
- Professional ASTG app icon

Fixed
- Tapping a video under "Up next" now plays it
- Back button leaves fullscreen first, then the video page
- Keyboard closes after searching, tap an error to retry
- Links in descriptions and comments are tappable
- Screen only stays on while a video plays

Credits
- Developed by Abdullah
- Engine: NewPipe Extractor (GPLv3)
