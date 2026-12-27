# Bol Buddy App (Android)

## Idea

- An offline-first Android voice practice companion for kids that listens to them recite Maths tables or poems or question answers and gives instant Green (correct) or Red (try again) visual feedback.

- Also, if there are multiple question/answers screenshot, it should be able to ask questions and then listen to answer for that question

- Poems/Question/Answers can be share via image or text, it should be able to extract

- It can be in both english and hindi, no other language as of today to support

- For voice TTS evaluate the use of Verba-TTS (Indic-Zero)

## use Case

- When child tries to learn something, it sees and learns, but when recites it does not know if they are leadning correctly or not.

- this app will help them doing the self study by truly reciting and getting feedback

## Feedback

### Phase 1:

- Only red and green light indicating the wrong and right. Since kid will be speaking in a flow, so it will remian green and if missed something will turn red, and then correc then green. Once user marks it manually finish, then it will show how many red were there

- It can show what all missed/wrong if possible

### Phase 2:

- use of TTS to give feedback what all was wrong

## Important

- Since kids will be using need to be flexible with the pronunciation
- They will use indian terminology like for tables "2 2 ja 4, 2 3 ja 6, 2 4 ja 8"...
- For now lets focus only on Indian accent - hindi/English

## Who it is for

- Students of all classes, KG to Class 12
- Kids whose parents are not educated enough to help them learn and prepare for exams. The child should be able to use the app alone, without a parent who can read the lesson or check the answers
- More than one kid on the same phone, each with their own present and past classes
- A new, lost or broken phone should not mean lost work. The parent can turn on a Google backup in Settings; it is always encrypted, so the phone needs a screen lock and Android 9. It keeps only the content and progress; voice models are downloaded again when the app starts

## How content is organised

- It should feel like a book: Kid > Class > Subject > Book > Chapter > Items
- One subject can have more than one book, mostly for seniors. When a subject has only one book, the child should not have to go through an extra step
- The present class is what shows. Past classes are only an archive, so they sit behind a small dropdown and take no space on the screen
- Items in a chapter: question/answers, fill in the blanks, word meanings, dictation, poems
- Tables are there by default for every kid of every class, either one table in order or random questions. They do not belong to any book

## Adding content

- Scan with the camera, speak, copy paste, open a PDF, or share from another app. It has to be easy enough for a kid or a parent who is not used to apps
- Many scans will be handwritten pages (school notebook), not only printed text books. A person reads those aloud with the photo on the page, because no offline reader is reliable enough yet

## Learning before practising

- Mithu can read a whole chapter to the child first, line by line, without asking anything. Then the child practises it

## Checking answers

- Question/answers and similar long answers: show the % of the answer that matched, so the kid can be more precise
- Word meanings, fill in the blanks, dictation, tables: only right or wrong, no %
- Dictation: the app speaks the word and the kid spells it. The word is never shown before the answer is checked

## Timetable

- Parents/kids can plan the week and the month, so that studies are planned better
- All exams of the year stand on one page: the three or four big ones with their first and last day, which most parents know at the start of the year, and the class tests. A big exam opens as a date sheet, where one tap gives a subject its day. What will be asked can be added later: some chapters or the whole subject. From then on the subject shows how much is learnt, and always the days left
- A counter in the notifications before each planned lesson: from 15 minutes before, back at 10 and 5 minutes if it was removed. Asked for the first time the app opens, and changed in the settings

## Reports

- For today, 7 days, 30 days, 90 days and the whole period, always showing the improvement
- Can be opened from subject to book to chapter to a single item in the chapter
- Shows how many planned lessons were done, and day by day which were done or missed

## Look and feel

- Clean UI, probably different for different classes (a KG kid and a Class 10 student should not get the same screens). KG has picture pages with topics such as fruits, vehicles and animals, Class 1 to 8 notebook pages, Class 9 to 12 calm pages with the next exam first

## Voice

- The app speaks with a natural female voice (Kokoro, Hindi and Indian English), and falls back to the phone's own voice

## Still to be decided

- Where the correct answers come from when the parent cannot provide them
- Whether the app can hear single letters well enough for spelling (b, d, e, p, t sound alike). Tapping the letters is the backup. How Hindi words are spelled is also open
- Language of the app's own screens (only English today), and whether they are also read aloud
