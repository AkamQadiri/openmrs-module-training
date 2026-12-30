# OpenMRS Training Module

An OpenMRS module for building and running training courses with lessons and practical exercises, progress tracking, and automated assessment.

![A practical exercise, in which the student registers a patient and records a visit](docs/images/clinic-task.png)

The module is the backend. Students and training managers use it through the [OpenMRS Training App](https://github.com/AkamQadiri/openmrs-esm-training-app), whose README shows the other screens.

## Features

- **Course Management**: Create, publish, duplicate, retire and purge training courses, with an optional pass mark, learning objectives, audience and categories
- **Course Revisions**: Change a course that students take in a draft revision; students partway through finish the one they started
- **Assignments**: Assign a course to students, or once to everyone who has a role or works at a location, with an optional due date that can be moved, and report who completed what they were assigned
- **Multiple Exercise Types**:
  - Quiz exercises: Multiple choice with one or several right answers, true/false, fill-in-blank, matching, ordering, and sets of several questions
  - Practical exercises: Concept creation, form creation, and clinic tasks, in which students register a patient, start a visit and record observations, allergies and conditions
- **Progress Tracking**: Monitor learner enrollment, module completion, scores and performance, and reset a student's progress in a module or a course
- **Completion Records**: Each completed course gets a record with a verification code for its certificate, which a later reset keeps, and which anyone can check on a public page. A manager can revoke a certificate and restore it
- **Recertification**: Certificates can expire; a daily task then assigns the course again to the students it was assigned to
- **Regrading**: Grade the students' answers to an exercise again after its correct answer was fixed
- **Test Enrollments**: Managers try out an unpublished course in an enrollment that analytics leave out
- **Multi-language Support**: Localized courses, lessons and exercises
- **Media Support**: Upload and reference images, videos, PDFs, and audio files, and WebVTT captions for video and audio, in lessons, and an image in an exercise question
- **Course Archives**: Export a course with its media files and import it on another server
- **REST API**: Endpoints for all training resources
- **Automated Assessment**: Quiz answers are graded against the correct answer, and practical exercises against the concept, form or patient record the student created

## Prerequisites

- Java 8, or Java 21 to build against Platform 2.8
- Maven 3.6+
- OpenMRS Platform 2.6.0 or a later 2.x release
- OpenMRS Webservices.rest Module 2.44.0+

The module is compiled against the oldest supported versions, core 2.6.0 and REST 2.44.0, and does not run on core 3.x.

## Building from Source

```bash
mvn clean package
```

The `.omod` file will be generated in `omod/target/`. To run the tests against the newest supported versions, on Java 21:

```bash
mvn clean package -DopenmrsPlatformVersion=2.8.10 -DwebservicesRestVersion=3.6.0
```

Don't distribute an `.omod` built with these properties: it requires the versions it was built against.

## Installation

1. Build the module or download the `.omod` file
2. Navigate to **Administration > Manage Modules**
3. Upload and install the `.omod` file

Alternatively, copy the `.omod` to `~/.OpenMRS/modules/` and restart OpenMRS.

Run training on its own OpenMRS server, not on the one that holds patient records. The practical exercises have students create real concepts, forms and patients, students need privileges such as Manage Concepts, Manage Forms and Edit Patients to do them and can read every patient's record, and bulk-created student accounts share the server with everyone else. A copy of the production configuration, such as its concept dictionary and forms, makes the exercises match what the students will use.

## Courses

The module installs without courses. The `courses` folder has three, each in 13 languages, best taken in this order:

- `introduction-to-openmrs`: Introduction to OpenMRS
- `concept-dictionary-management`: Concept Dictionary Management
- `form-design-and-development`: Form Design and Development

Their practical exercises are written for the O3 reference application and use its CIEL concepts, visit types and encounter types.

To add a course to a server:

1. Download its ZIP file from a [release](../../releases)
2. In the O3 training app, choose **Import course** in the course catalog and pick the file. This needs the Manage Training Courses privilege, which the Training: Instructor role has
3. Publish the course, which is imported as an unpublished draft: choose **Edit course**, turn on **Status** and choose **Save details**

To make the ZIP file of a course from a clone of the repository instead:

```bash
git archive --output=introduction-to-openmrs.zip HEAD:courses/introduction-to-openmrs
```

To replace a course on the server with a newer version, retire the old course first, so that the new one keeps its name, then import the new ZIP file as a copy, which the app offers, and publish it. Students of the old course keep their progress and can finish it.

## Code Formatting

Every build formats the code with the OpenMRS formatter and adds missing license headers, using the configuration from the OpenMRS module parent POM. When the `CI` environment variable is set, the build checks formatting instead and fails on unformatted code.

## REST API

The module's endpoints are under `/ws/rest/v1/training/`. Resources follow the usual OpenMRS REST conventions: `v=ref|default|full|custom:(...)`, paging with `limit` and `startIndex`, and `includeAll=true` to include retired items. Deleting a course, lesson or exercise retires it, and posting `{"deleted": "false"}` to it unretires it; deleting a course module voids it. Deleting with `purge=true` removes a course, lesson or exercise from the database and needs the Purge Training Courses privilege. A course can be purged only if nobody enrolled in it, voided enrollments included, other than in test enrollments, which the purge deletes; and a lesson or exercise only if no course module that is not voided uses it and no student opened or attempted it in any module; purging also removes the voided modules that used it. A purge that breaks these rules gets 400 Bad Request. Courses, lessons and exercises have `names`, and courses and lessons `descriptions`, as objects of text by language tag, such as `{"en": "Forms", "pt-BR": "Formulários"}`; a request may also give a locale as `pt_BR`. The full representation includes them, and posting them replaces the existing ones; `name` and `description` give the text in the user's locale, else in the user's language, else in English. Custom representations take single properties and nest them as `exercise:(name)`; property paths such as `exercise.name` are rejected. A request names another object, such as the course of an enrollment, by its uuid, and gets 400 Bad Request for an object in its place. Courses, lessons and exercises have a `version` that every save changes. An update that gives the `version` it was made from gets 409 Conflict when someone else has saved since; an update without one saves over what is there. A request with invalid data, or one that breaks a rule of the course, such as opening a module before the required modules before it are completed, gets 400 Bad Request with the reasons in its message. The Legacy UI module's XSS filter HTML-escapes `&`, `<` and `>` in the body of every request; the training resources undo this for the requests it escaped, so that text is stored as it was typed. The filter also changes the query parameters of such requests, so a retire `reason` with spaces or those characters is stored as the filter left it.

| Path | Methods | Description |
| --- | --- | --- |
| `course` | GET, POST, DELETE | Courses. Search with `q` for text in a name or description, `category` for the uuid of a category, `revisionsOf` for every revision of the course with that uuid, and `published=true` for the published courses and the courses the user is enrolled in, whether or not those are published or retired, and sort with `sort=name` (by name in the user's language) or `sort=newest`; courses are otherwise in the order they were created. Users with neither the Manage Training Courses nor the View Training Analytics privilege get only the published courses that are not retired and the courses they are enrolled in, so that a student's courses stay listed after they are unpublished or retired, and get an unpublished course or its modules by uuid only if they are enrolled in it, else 404 Not Found. A course can be published only once it has a module, and the last module of a published course cannot be removed. Posting `{"copyOf": "<uuid>"}` creates an unpublished copy of a course with copies of its lessons and exercises, and posting `{"revisionOf": "<uuid>"}` creates its next revision the same way, from the latest one that is not retired. Publishing a revision marks the earlier ones `superseded`: they take no new students, and those enrolled finish the one they started. Purging the revision reopens the one it replaced. `revision` numbers the revisions from 1. Once students are enrolled in a course, which `hasStudents` tells managers in a custom representation, its pass mark and modules cannot change; a revision can change them. `validMonths`, from 2 to 120, is how long a certificate is valid, and null for one that does not expire. `categories` are posted as uuids; `objectives`, one on each line, and `audience` are texts by language. `estimatedMinutes` adds up the estimates of the lessons and exercises, and `passMark`, from 1 to 100, is the percentage of required exercises a student must answer correctly to pass. The full representation includes the texts, the modules and `languages`, the languages that every text of the course has, other than the concept names and form question IDs that students find in the dictionary or type, which grading accepts in any language. |
| `course/{uuid}/module` | GET, POST, DELETE | The lessons and exercises of a course, in order. A module has a `moduleType` (`LESSON` or `EXERCISE`), a `sortWeight`, a `lesson` or an `exercise`, and `required`, which must be true or false. The modules of a course with students cannot be added, changed or removed; create a revision of the course instead. |
| `category` | GET, POST, DELETE | The categories that courses are grouped by, sorted by name. `names` is a text by language and needs English. Deleting a category takes its courses out of it. Changing categories needs the Manage Training Courses privilege. |
| `lesson` | GET, POST, DELETE | Lessons. `content` is a JSON array of blocks such as headings, paragraphs, lists, alerts, images, videos, audio, files and tables, defined in `api/src/main/resources/org/openmrs/module/training/schemas/lesson-content.schema.json`. An image, video, audio file or file can have another one for a language, as `"languages": {"fr": {"uuid": "<media uuid>"}}`. Listing all lessons, and searching them with `q` for text in a name in any language, needs the Manage Training Courses privilege. |
| `exercise` | GET, POST, DELETE | Exercises, each with an optional `estimatedMinutes`. `content`, the correct answer (`validation`) and the `feedback` messages are JSON. Each graded type has its own `validation` shape, defined in `api/src/main/resources/org/openmrs/module/training/schemas/exercise-validation-*.schema.json`; a true/false answer is a JSON boolean, and a multiple choice answer is the list `correctAnswers`, which has several only with `multipleAnswers` set in the content. `shuffleOptions` has clients show the options in a random order. `feedback` can hold a message for each option, under `options`. A `QUESTION_SET` holds 2 to 30 questions of the quiz types in `content.questions`, each with an `id` such as `q1`, a `type` and its own `content`, and their answers and messages by id in `validation.questions` and `feedback.questions`. Each of its questions counts in the score as an exercise of its own does. Once students have answered it, its questions cannot be added, removed or changed to another type; before that, doing so voids the attempts of authors who tried it out and of students who have not submitted theirs. Concept creation, form creation and `CLINIC_TASK` exercises need no `validation`, because they are graded against what the student created or recorded. The content of every type may have an `image` shown with the question, as `{"uuid": "<media uuid>", "alt": {"en": "..."}}` or with a `url` in place of the `uuid`, and with `languages` as in a lesson, defined in `exercise-image.schema.json`. The answer must fit the content: a multiple choice answer is among the options, a matching answer matches every left item to a right item, an ordering answer orders every item, and each blank of a fill-in-the-blank text has an option as its answer and is in every translation of the text. The items of an ordering exercise are saved in an order that puts none in its correct place, and the right items of a matching exercise in an order that puts none beside the left item it matches (which cannot be done when every left item matches the same right item and there is no other, as with a single pair), so that the order does not give the answer away. Saving the exercise again with the same items keeps the saved order, whatever order they are posted in, unless the saved order gives the answer away, so that the items stay where a student in the middle of the exercise saw them. The type of an exercise that students have answered cannot change. `validation`, `feedback` and `answered`, which a custom representation can ask for and which says whether students outside test enrollments have answered the exercise, are readable only with the Manage Training Courses privilege, and listing all exercises, and searching them with `q` for text in a name in any language, needs it too. Changing the answer doesn't regrade the students' attempts until `exercise/{uuid}/regrade` is posted; `regradedBy` and `dateRegraded` say who last did and when, and are null before then. |
| `exercise/{uuid}/regrade` | POST | Grades the students' answers to the exercise again with its current answer, after a fix to it. In every enrollment that is not voided, in every course that uses the exercise, the first graded attempt, which the score counts, is graded again; later attempts keep their grade. The `score` and `passed` of a completed course are worked out again with the pass mark the course was completed with, in the enrollment and its current completion record. `dateCompleted` stays, and the progress through the course does not change. An attempt at a practical exercise is graded against the concept, form or patient it was graded against before, as it is now and in the student's default language; one whose concept, form or patient no longer exists, or whose student started another attempt since (and so has most likely changed it), is left as it was and not counted. Takes no body and returns `{"regraded": <attempts graded again>, "changed": <attempts whose grade changed>}`. Needs the Manage Training Courses privilege, and for a practical exercise the privileges to get what it grades, such as concepts, forms or patients, which the Training: Instructor role has through the student role; 404 Not Found for an unknown exercise. |
| `exercise/{uuid}/check` | POST | Grades `{"response": {...}}` as an attempt would be, without keeping it, for authors who preview the exercise. Returns the grade with its messages. Needs the Manage Training Courses privilege. |
| `enrollment` | GET, POST | Enrollments. Posting `{"course": "<uuid>"}` enrolls the authenticated user in a published course that is not retired, or returns the enrollment the user already has. A user with the Manage Training Courses privilege can also enroll in an unpublished course; that enrollment has `test` set, and analytics leave it out. Once the course is published, enrolling again makes it a real enrollment, enrolled then and started from the beginning. Search with `user` and `course` uuids, and with `q` for words that are each in the student's username or name; a search without `user` leaves test enrollments out. With the View Training Analytics privilege, `assigned=true` finds the enrollments someone assigned, for a report of who completed what they were assigned: it leaves out test enrollments but keeps retired courses, whose students can still finish them, narrows by `course` (with its revisions), by `role` uuid, by `location` uuid (the users whose default location it is, or one inside it), by `status`, by `q`, by `completedLate=true` for those completed after the due date, and by `completedFrom` and `completedTo`, dates such as `2026-12-31` for the days, in the server's time zone, the course was completed on, and lists those due first. Searches are paged in the database, and `totalCount=true` adds the number of matches. The `status` filter takes one of five states, and each enrollment is in one of them: `NOT_STARTED` (no `lastAccessedModule`) or `IN_PROGRESS` while the course is not completed and not past its due date, `OVERDUE` once it is, `COMPLETED` for a course completed with a pass or without a pass mark, and `NOT_PASSED` for one completed below its pass mark or whose certificate was revoked. The representation has no status property; it follows from `dateCompleted`, `lastAccessedModule`, `overdue`, `passed` and `revoked`, where `overdue` says whether the course was not completed by `dateDue` as the server tells by the day in its time zone, so that every client agrees with the `status` filter. `score` is the percentage of the counted exercises (the required ones, or all if none is required) that the student answered correctly at the first graded attempt, where a set of questions counts as many as it has (retries are for learning and don't raise it). It is kept from when the student completed the course, with the course's pass mark then as `passMark`, so that a later change to the course does not change a result already given; both are null until the course is completed, and `score` also when the course needs no exercises. `passed` says whether the share of counted exercises answered correctly reached `passMark`, compared before the share is rounded down to `score`, so that 2 of 3 (66) does not pass a mark of 67; it is null without a pass mark, and true for a course without exercises. `verificationCode` is the code of the current completion record (see `completion`), null while the course is not completed. `dateAssigned` is when the course was last assigned to the student, null if it is not assigned, and `assignedBy` who assigned it. `dateExpires` is the last day the certificate is valid, and `canRetake` says whether the student can take the course again, which opens 30 days before that day or when the certificate is revoked: posting `{"retake": true}` then starts the latest revision from the beginning and returns the enrollment in it, which students can do for themselves. The earlier certificate stays valid until it expires. A daily task does the same for the students the course is assigned to, with the day the certificate expires as the new due date, or with none after a revoked certificate; it is `Training: Retakes` among the scheduler's tasks, where an administrator can change its time. With the Manage Training Courses privilege, posting `{"dateDue": "<date>"}`, or null for none, moves the due date of an assigned course that is not completed, posting `{"assigned": false}` to an enrollment takes the assignment off, with its `dateDue` and `dateAssigned`, and posting `{"reset": true}` resets the student's progress in the course and voids their feedback, so that they can give it again; courses are assigned at `assignment`. |
| `enrollment/{uuid}/progress` | GET, POST, DELETE | Progress through the course. Posting `{"courseModule": "<uuid>"}` records that the student opened the module; adding `"completed": true` completes it. Either needs the required modules before it to be completed. Opening a later module completes the lessons the student opened before it; an exercise is completed only once it is done: an optional one once the student submitted an answer, right or wrong, and a required one once an answer was correct or used up the only try. Completing an exercise that is not done gets 400 Bad Request, and an exercise the student skipped counts neither as done nor, in the score, as wrong until it is answered. The enrollment's `progressPercentage` counts the completed required modules, or all modules if none is required, and `dateCompleted` is set once they are all completed, which adds a completion record. Once the course is completed, an exercise's progress has `countedInScore` set to whether the result counted it, and is null before. Deleting a module's progress resets the module, and needs the Manage Training Courses privilege. A reset deletes the progress and voids the attempts, which then no longer count. |
| `enrollment/{uuid}/attempt` | GET, POST | Exercise attempts. Posting `{"exercise": "<uuid>"}` starts an attempt; posting `{"response": {...}}` to `attempt/{uuid}` submits the answer and returns the graded attempt with any `evaluationErrors`. A missing or blank response, or one larger than 64 KB, is rejected. Posting `{"draft": {...}}` instead keeps an unfinished answer, which the open attempt then returns as its `response`. A concept or form creation response may leave out `conceptUuid` or `formUuid` when the exercise requires a name; the student's concept with that fully specified name, or form with that name, followed by ` - ` and the student's username (or system ID, for a user without a username, such as the admin account), is graded then, and there must be exactly one. The saved response then gives its uuid. When no concept or form is found, or it is someone else's, the submission is rejected with 400 and the attempt stays open, since finding nothing to grade is not a wrong answer. A clinic task's response is empty: it is graded against the patient with the task's name whom the student registered last since beginning the course, and what the student recorded for the patient. A fill-in-the-blank response gives, for each blank, the English text of the chosen option. A graded attempt has the `feedback` for the whole answer, `optionFeedback` for each option chosen, and for a set of questions `questions` with the grade and messages of each; its response is `{"answers": {"q1": {...}}}`. Once the attempt is correct, or the exercise allows no retries, the student has no other attempt at it open and no other course has it, the attempt's `correctAnswer` gives the answer in the shape of a response, such as `{"selectedOptions": ["b"]}`, with a fill-in-the-blank answer in English; before then, and for practical exercises, it is null. |
| `enrollment/{uuid}/feedback` | GET, POST | The student's ratings of a completed course: `clarityRating`, `difficultyRating`, `usefulnessRating` and `overallRating` from 1 to 5, and an optional `comment`. |
| `analytics/course/{uuid}` | GET | Enrollment counts (in progress, not started yet, completed, completed below the pass mark, assigned and overdue), where `completedEnrollments` leaves out those in `notPassedEnrollments`, the average score of the students who completed the course, passed or not, and, with a pass mark, how many passed, how many students started and completed each module and how they did on each exercise, and a feedback summary. An exercise's `averageAttempts` counts each student's attempts until their first correct one, and `answerDistribution` counts the first answers to a multiple choice or true/false exercise. A set of questions has these for each question, in `questions`. |
| `analytics/user/{uuid}` | GET | A user's course counts and progress. `coursesCompleted` leaves out the courses completed below the pass mark, which `coursesNotPassed` counts. A course is in progress once the user has opened a module of it and until it is completed. Users can read their own; reading another user's needs the View Training Analytics privilege. |
| `analytics/assigned` | GET | How many assigned enrollments are in each status, as `NOT_STARTED`, `IN_PROGRESS`, `COMPLETED`, `NOT_PASSED` and `OVERDUE`, and how many of them were completed late, as `completedLate`, for a summary of the report of assigned training. Takes the report's filters but `status`. Needs the View Training Analytics privilege. |
| `role` | GET | The roles that a course can be assigned to and the report of assigned training filtered by, as `uuid` and `display`, leaving out Anonymous and Authenticated, which every user has. Core's `role` resource lists them only to users with the Manage Roles privilege. Needs the Manage Training Courses or View Training Analytics privilege. |
| `completion` | GET, POST | Completion records. The module adds one each time an enrollment is completed, except a test enrollment, with `verificationCode`, `user`, `course`, `dateCompleted`, `score`, `passMark` and `passed` as the enrollment had them; a reset or a reopening leaves the records, and a regrade updates the current one. The code is 10 characters from `23456789ABCDEFGHJKMNPQRSTUVWXYZ`. Search with `user` (a uuid) for a user's records, newest first, leaving out those of voided enrollments, or with `code` for the record with a verification code, in any case and ignoring spaces and dashes, which finds no record of a voided enrollment. Users read their own records; reading another user's, or looking up a code that is not one of their own, needs the View Training Analytics or Manage Training Courses privilege, else 403 Forbidden. `status` is `VALID`, `EXPIRED`, `REVOKED` or `NOT_PASSED`. With the Manage Training Courses privilege, posting `{"revoked": true, "revokeReason": "..."}` revokes the certificate, whose enrollment then counts as not passed, and posting `{"revoked": false}` restores it. The student can read the reason. |
| `certificate?code=<code>` | GET | A web page, in the browser's language, where anyone checks a certificate by its verification code without signing in. It shows whether the certificate is valid, expired or revoked, the student's name, the course, and the dates it was completed on and is valid until. A completion below the pass mark is not found, as it has no certificate. |
| `assignment` | POST | Assigns a published course, as `{"course": "<uuid>", "users": ["<uuid>", ...], "dateDue": "<date>"}`, or with `"role": "<uuid>"` in place of `users` to everyone who has the role now; users who have it only through a role that inherits it, and users who get it later, are not assigned, as the report of assigned training filtered by the role leaves them out too. `"location": "<uuid>"` assigns it to everyone whose default location is that one or one inside it now. `dateDue` is optional: a date such as `2026-12-31`, not a time, due through the end of that day in the server's time zone and overdue from the next day. It may be today but not earlier. Assigning sets each enrollment's `dateAssigned` to now. A user who already has the course assigned, completed or not, keeps that assignment and its due date, so that assigning a role again to reach its new members moves no one's deadline; `enrollment` changes a due date. A user partway through an earlier revision gets the assignment on that one. A manager's test enrollment becomes a real one, enrolled then and started from the beginning, as the course may have changed since the try-out. Each user must be able to take courses. Returns `{"assigned": <count>, "alreadyAssigned": <count>, "alreadyCompleted": <count>}`, where `alreadyCompleted` counts the users among the `assigned` who had already completed the course, which they take again only once `canRetake` allows it, or after a reset. Needs the Manage Training Courses privilege. |
| `student` | POST | Creates a student account, as `{"username": "...", "password": "...", "givenName": "...", "familyName": "...", "gender": "F", "defaultLocation": "<uuid>"}`; `familyName` and `defaultLocation` are optional, and `gender` is `M`, `F`, `O` or `U`. The user gets the Training: Student role only, whatever roles the request gives, and must change the password at the next login. Core's rules for usernames, names and passwords apply, and a username or system id another user has and a retired location are refused; all get 400 Bad Request. The daemon user saves the person and user, recording the caller as their creator, so the caller needs no privilege to add people or users, which core would also accept for editing any person; core records the daemon user as who last changed the user, as it sets the password. Students are created one at a time. Returns 201 Created with the user's `uuid` and `username`. Needs the Manage Training Courses privilege and, as core requires to give a role, the privileges of the student role, which the Training: Instructor role has through inheriting it; a caller without them gets 400 Bad Request. |
| `studentmetadata` | GET | The concepts and forms that students named in graded answers to concept and form creation exercises, newest first, with the student, exercise, course and whether the item is retired. Search with `q` for words that are each in the name, the student's name, the exercise or the course; page with `startIndex` and `limit`. The response has `totalCount`. Needs the Manage Training Courses privilege. |
| `studentmetadata/{uuid}` | DELETE | Retires the concept or form with that uuid, with an optional `reason` of at most 255 characters. The daemon user retires it and records the caller as who retired it, so the caller needs no privilege to manage concepts or forms; core records the daemon user as who last changed it. Returns 404 if `studentmetadata` does not list it, 400 if the reason is longer or core rejects the retirement, and 204 if it was already retired. Needs the Manage Training Courses privilege. |
| `media` | POST | Uploads a lesson or exercise media file as the multipart field `file` and returns its `uuid`, `filename`, `size` and `contentType`. Image, video, audio and file blocks reference the uuid as `properties.uuid`, or link to a file elsewhere as `properties.url`, which must start with `http://` or `https://`; an exercise references the image of its question as `content.image.uuid` or `content.image.url`, with its alt text as `content.image.alt`. Video and audio blocks reference WebVTT caption files as `properties.captionFiles`, a list of `{"language", "uuid"}`. Needs the Manage Training Courses privilege. |
| `media/{uuid}` | GET, DELETE | GET serves the file with its content type, to users with the Get Training Courses privilege, for the browser to show, or with `download=true` to save. Every file but a PDF is served with `Content-Security-Policy: sandbox`, so that a file that can hold script cannot run it; browsers do not show a sandboxed PDF. DELETE voids the media, which then is no longer served, and needs the Manage Training Courses privilege. |
| `coursearchive` | POST | Imports a course archive, or a `course.json` on its own, sent as the multipart field `file`, and returns the new course's uuid and name. A course already on the server is refused with 409 Conflict; `?asCopy=true` imports it under new uuids. When a course that is not retired has one of the imported course's names in the same language, the names get the word for a copy, as a duplicate's do. Needs the Manage Training Courses privilege. See [Course Archives](#course-archives). |
| `coursearchive/{uuid}` | GET | Downloads the course as a course archive. Needs the Manage Training Courses privilege. |

### Example Usage

```bash
# Get the published courses and the courses the user is enrolled in
GET /ws/rest/v1/training/course?published=true

# Enroll in a course
POST /ws/rest/v1/training/enrollment
{"course": "<course uuid>"}

# Start an attempt at an exercise, then submit the answer
POST /ws/rest/v1/training/enrollment/<enrollment uuid>/attempt
{"exercise": "<exercise uuid>"}

POST /ws/rest/v1/training/enrollment/<enrollment uuid>/attempt/<attempt uuid>
{"response": {"answer": true}}
```

## Configuration

### Privileges

The module defines five privileges:

- **Get Training Courses**: View courses, lessons and exercises
- **Manage Training Courses**: Create, edit, publish, retire and unretire courses, lessons and exercises, upload media, try out unpublished courses, assign courses, reset students' progress, revoke certificates, create student accounts, and retire the concepts and forms students created
- **Purge Training Courses**: Delete courses, lessons and exercises that no student has used from the database. None of the module's roles has it.
- **Take Training Courses**: Enroll in courses, work through them, submit exercise attempts and give feedback
- **View Training Analytics**: View analytics and other users' enrollments

### Roles

When the module starts, it creates three roles with the privileges below if they do not exist yet. Their uuids are fixed, so that clients can assign them through the REST API. Existing roles are changed only when a module upgrade brings a new version of their privileges: the first start of that version gives each role the privileges that the versions after the one last applied added, and records the version in the `training.roleVersion` global property. Otherwise the module leaves the roles alone, so that privileges an administrator adds or takes away stay.

- **Training: Student** (`4d8a8a2e-7b8e-4c42-9c4b-1f6e3f0b8a01`): Get Training Courses and Take Training Courses, Get People (O3 needs it to sign the user in), Get Providers (REST module versions before 3.x need it for the session), Get Users (O3 and the module look up the signed-in user by uuid), and the privileges to do the exercises, such as registering patients, starting visits, recording observations, allergies and conditions, and creating concepts and forms, and to read what O3's patient chart and visit form show, such as orders, programs, queue entries, appointments and beds, but not to delete patients or manage other metadata such as concept classes, concept sources or encounter types
- **Training: Instructor** (`4d8a8a2e-7b8e-4c42-9c4b-1f6e3f0b8a02`): Manage Training Courses, View Users, Get People, View People, Get Providers and Get Roles; inherits the Student and Analyst roles. Instructors create student accounts through the module's `student` endpoint, so the role has no privilege to add, edit or delete people or users: core lets whoever can add people edit any person, whoever can add users give them any role whose privileges they hold, and whoever can edit users change any user's password, an administrator's included
- **Training: Analyst** (`4d8a8a2e-7b8e-4c42-9c4b-1f6e3f0b8a03`): Get Training Courses, View Training Analytics, Get People, Get Providers, Get Users (to search students), and Get Roles and Get Locations (to filter the report of assigned training by role and location)

### Global Properties

- **training.media.maxFileSize**: Largest media file in bytes that can be uploaded, a whole number from 1. Default: 52428800 (50 MB)
- **training.media.allowedMimeTypes**: Comma-separated MIME types that can be uploaded. Default: JPEG, PNG, GIF and WebP images, MP4 and WebM video, PDF, MP3, WebM, MP4 and Ogg audio, and WebVTT captions. SVG is left out because an SVG file can contain scripts.
- **training.roleVersion**: The version of the training roles' privileges last applied to the roles, which the module sets. Lowering it makes the next start apply the versions after it again, and deleting it makes the next start give the roles every privilege they lack.

Each media file has a row in the `training_media` table, and the file itself is stored in the `training/media` folder of the OpenMRS application data directory, named by the media's uuid. A lesson or exercise links to the file through `/ws/rest/v1/training/media/{uuid}`. Deleting media voids its row and keeps the file, as voided data stays in the database.

OpenMRS core refuses a multipart request larger than its `maxUploadSize`, 75000000 bytes (75 MB) in core's `openmrs-servlet.xml`, before the module sees it. A `training.media.maxFileSize` above that has no effect, and a course archive larger than that cannot be imported.

A proxy in front of OpenMRS can have a lower limit. The gateway of the O3 3.8.0 reference application runs nginx without `client_max_body_size`, so it refuses any upload larger than nginx's default of 1 MB with a 413, which rules out most photos and videos. Raise it in the gateway's nginx configuration, for example to `client_max_body_size 75000000;` to match core.

## Course Archives

A manager can export a course from its page and import one from the course catalog. The archive is a ZIP file with the course, its modules, lessons and exercises in `course.json`, followed by each media file the lessons and exercises show as `media/<uuid>`. An import refuses any other file, and skips folder entries and the `__MACOSX/` folder and `.DS_Store` files that macOS adds when it compresses a folder. A `course.json` on its own can be imported too, for a course without media files. An imported course is an unpublished draft. It keeps the uuids from the archive, so importing the same course twice is refused, and the catalog offers to import it as a copy instead, under new uuids, such as for a newer version of a course whose earlier version students have taken. A revision is exported and imported as a course of its own. The course's categories come with it: a category the server lacks is created. When a course that is not retired has one of its names in the same language, its names get the word for a copy, such as "Forms (copy)", so that students can tell the two apart. Its media files are always stored again under new uuids. `api/src/main/resources/org/openmrs/module/training/schemas/course-archive.schema.json` defines the format of `course.json`. A lesson or exercise that two courses share can therefore come to another server with only one of them; the other course's archive is refused until it is imported as a copy.

## Known Limitations

- A lesson, exercise or media file of an unpublished course can be read by anyone with the Get Training Courses privilege who has its uuid, since lessons and media files can be shared between courses.
- If a manager adds an exercise that allows no retries to a second course after a student saw its correct answer in the first, the student can answer it in the second course knowing the answer.
- Practical exercises check that the student created the concept, form or patient record, not that they did it alone: students can view other students' concepts and forms, which end in their usernames, and copy them, such as by importing a form's schema.
- Resetting a concept or form creation exercise, or taking the course again, keeps the concept or form the student created, so the student can pass again without building it anew, in a copy of the course as well. A clinic task asks for a newly registered patient. To have the student build it again, retire it under "Student concepts and forms" in the training app first.

## Development Scripts

`scripts/dev` holds test courses and scripts for development servers.

- `test-courses/*.json`: Five small courses that together use every exercise type and every lesson block but audio and file. Their image and video link to other sites, so they show only where the server's Content Security Policy allows those sites
- `import-courses.sh`: Imports course files and folders and publishes each course
- `truncate-user-data.sql`: Deletes enrollments, progress, attempts, feedback and completion records
- `truncate.sql`: Deletes all of the module's data
- `uninstall.sql`: Drops the module's tables and removes its roles, privileges, global properties and Liquibase history; the media files in the application data directory are left for you to delete

To load the courses and test courses into a running server:

```bash
OPENMRS_URL=http://localhost:8080/openmrs OPENMRS_USER=admin OPENMRS_PASSWORD=... \
  scripts/dev/import-courses.sh courses/* scripts/dev/test-courses/*.json
```

The SQL scripts are for development servers and work only with MySQL. Run them with, for example, `mysql -u openmrs -p openmrs < scripts/dev/truncate.sql`.

## License

This module is licensed under the [Mozilla Public License 2.0](https://www.mozilla.org/en-US/MPL/2.0/) with the [Healthcare Disclaimer](https://openmrs.org/license) that applies to all OpenMRS code. See [LICENSE](LICENSE).

## Author

Akam Qadiri
