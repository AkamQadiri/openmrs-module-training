# OpenMRS Training Module

An OpenMRS module for building and running training courses with lessons and practical exercises, progress tracking, and automated assessment.

## Features

- **Course Management**: Create, publish, and retire training courses
- **Multiple Exercise Types**:
  - Quiz exercises: Multiple choice, true/false, fill-in-blank, matching, ordering
  - Practical exercises: Concept creation, form creation with automated validation
- **Progress Tracking**: Monitor learner enrollment, module completion, and performance
- **Multi-language Support**: Localized courses, lessons and exercises
- **Media Support**: Upload and reference images, videos, PDFs, and audio files
- **Course Archives**: Export a course with its media files and import it on another server
- **REST API**: Endpoints for all training resources
- **Automated Assessment**: Quiz answers are graded against the correct answer, and practical exercises against the concept or form the student created

## Prerequisites

- Java 8+
- Maven 3.6+
- OpenMRS Platform 2.6.0 or a later 2.x release
- OpenMRS Webservices.rest Module 2.44.0+

The module is compiled against the oldest supported versions, core 2.6.0 and REST 2.44.0, and does not run on core 3.x.

## Building from Source

```bash
mvn clean package
```

The `.omod` file will be generated in `omod/target/`. To run the tests against the newest supported versions:

```bash
mvn clean test -DopenmrsPlatformVersion=2.8.10 -DwebservicesRestVersion=3.6.0
```

Don't distribute an `.omod` built with these properties: it requires the versions it was built against.

## Installation

1. Build the module or download the `.omod` file
2. Navigate to **Administration > Manage Modules**
3. Upload and install the `.omod` file

Alternatively, copy the `.omod` to `~/.OpenMRS/modules/` and restart OpenMRS.

## Code Formatting

Every build formats the code with the OpenMRS formatter and adds missing license headers, using the configuration from the OpenMRS module parent POM. When the `CI` environment variable is set, the build checks formatting instead and fails on unformatted code.

## REST API

The module's endpoints are under `/ws/rest/v1/training/`. Resources follow the usual OpenMRS REST conventions: `v=ref|default|full|custom:(...)`, paging with `limit` and `startIndex`, and `includeAll=true` to include retired items. Deleting a course, lesson or exercise retires it, and posting `{"deleted": "false"}` to it unretires it; deleting a course module voids it. Deleting with `purge=true` removes a course, lesson or exercise from the database and needs the Purge Training Courses privilege. A course can be purged only if nobody enrolled in it, voided enrollments included, and a lesson or exercise only if no course module that is not voided uses it and no student opened or attempted it in any module; purging also removes the voided modules that used it. A purge that breaks these rules gets 400 Bad Request. Courses, lessons and exercises have `names`, and courses and lessons `descriptions`, as objects of text by locale, such as `{"en": "Forms", "fr": "Formulaires"}`. The full representation includes them, and posting them replaces the existing ones; `name` and `description` give the text in the user's locale, else in the user's language, else in English. Custom representations take single properties and nest them as `exercise:(name)`; property paths such as `exercise.name` are rejected. A request with invalid data, or one that breaks a rule of the course, such as opening a module before the required modules before it are completed, gets 400 Bad Request with the reasons in its message.

| Path | Methods | Description |
| --- | --- | --- |
| `course` | GET, POST, DELETE | Courses. Search with `q` for text in a name or description and `published=true` for published courses only. Users with neither the Manage Training Courses nor the View Training Analytics privilege get only the published courses that are not retired. The full representation includes the modules. |
| `course/{uuid}/module` | GET, POST, DELETE | The lessons and exercises of a course, in order. A module has a `moduleType` (`LESSON` or `EXERCISE`), a `sortWeight`, a `lesson` or an `exercise`, and `required`. |
| `lesson` | GET, POST, DELETE | Lessons. `content` is a JSON array of blocks such as headings, paragraphs, lists, alerts, images, videos and tables. |
| `exercise` | GET, POST, DELETE | Exercises. `content`, the correct answer (`validation`) and the `feedback` messages are JSON. Each graded type has its own `validation` shape, defined in `api/src/main/resources/org/openmrs/module/training/schemas/exercise-validation-*.schema.json`; a true/false answer is a JSON boolean. Concept and form creation exercises need no `validation`, because they are graded against what the student created. `validation` and `feedback` are readable only with the Manage Training Courses privilege. |
| `enrollment` | GET, POST | Enrollments. Posting `{"course": "<uuid>"}` enrolls the authenticated user in a published course that is not retired, or returns the enrollment the user already has. Search with `user` and `course` uuids. |
| `enrollment/{uuid}/progress` | GET, POST | Progress through the course. Posting `{"courseModule": "<uuid>"}` records that the student opened the module; adding `"completed": true` completes it. Either needs the required modules before it to be completed. The enrollment's `progressPercentage` counts the completed required modules, or all modules if none is required, and `dateCompleted` is set once they are all completed. |
| `enrollment/{uuid}/attempt` | GET, POST | Exercise attempts. Posting `{"exercise": "<uuid>"}` starts an attempt; posting `{"response": {...}}` to `attempt/{uuid}` submits the answer and returns the graded attempt with any `evaluationErrors`. A missing or blank response is rejected. |
| `enrollment/{uuid}/feedback` | GET, POST | The student's ratings of a completed course: `clarityRating`, `difficultyRating`, `usefulnessRating` and `overallRating` from 1 to 5, and an optional `comment`. |
| `analytics/course/{uuid}` | GET | Enrollment and completion counts, how many students started and completed each module and how they did on each exercise, and a feedback summary. |
| `analytics/user/{uuid}` | GET | A user's course counts and progress. Users can read their own; reading another user's needs the View Training Analytics privilege. |
| `media` | POST | Uploads a lesson media file as the multipart field `file` and returns its `uuid`, `filename`, `size` and `contentType`. Image and video blocks reference the uuid as `properties.uuid`. Needs the Manage Training Courses privilege. |
| `media/{uuid}` | GET, DELETE | GET serves the file with its content type, to users with the Get Training Courses privilege. DELETE voids the media, which then is no longer served, and needs the Manage Training Courses privilege. |
| `coursearchive` | POST | Imports a course archive, or a `course.json` on its own, sent as the multipart field `file`, and returns the new course's uuid and name. Needs the Manage Training Courses privilege. See [Course Archives](#course-archives). |
| `coursearchive/{uuid}` | GET | Downloads the course as a course archive. Needs the Manage Training Courses privilege. |

### Example Usage

```bash
# Get the published courses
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
- **Manage Training Courses**: Create, edit, publish, retire and unretire courses, lessons and exercises, and upload media
- **Purge Training Courses**: Delete courses, lessons and exercises that no student has used from the database. None of the module's roles has it.
- **Take Training Courses**: Enroll in courses, work through them, submit exercise attempts and give feedback
- **View Training Analytics**: View analytics and other users' enrollments

### Roles

When the module starts, it creates three roles if they do not exist yet. Their uuids are fixed, so that clients can assign them through the REST API.

- **Training: Student** (`4d8a8a2e-7b8e-4c42-9c4b-1f6e3f0b8a01`): Get Training Courses and Take Training Courses, Get People (O3 needs it to sign the user in), and the core privileges the exercises need, such as registering patients and creating concepts and forms
- **Training: Instructor** (`4d8a8a2e-7b8e-4c42-9c4b-1f6e3f0b8a02`): Manage Training Courses and the privileges to create user accounts; inherits the Student and Analyst roles
- **Training: Analyst** (`4d8a8a2e-7b8e-4c42-9c4b-1f6e3f0b8a03`): Get Training Courses, View Training Analytics and Get People

### Global Properties

- **training.media.maxFileSize**: Largest media file in bytes that can be uploaded. Default: 52428800 (50 MB)
- **training.media.allowedMimeTypes**: Comma-separated MIME types that can be uploaded. Default: JPEG, PNG, GIF and WebP images, MP4 and WebM video, PDF, and MP3 and WebM audio. SVG is left out because an SVG file can contain scripts.

Each media file has a row in the `training_media` table, and the file itself is stored in the `training/media` folder of the OpenMRS application data directory, named by the media's uuid. A lesson links to the file through `/ws/rest/v1/training/media/{uuid}`. Deleting media voids its row and keeps the file, as voided data stays in the database.

OpenMRS core refuses a multipart request larger than its `maxUploadSize`, 75000000 bytes (75 MB) in core's `openmrs-servlet.xml`, before the module sees it. A `training.media.maxFileSize` above that has no effect, and a course archive larger than that cannot be imported.

A proxy in front of OpenMRS can have a lower limit. The gateway of the O3 3.8.0 reference application runs nginx without `client_max_body_size`, so it refuses any upload larger than nginx's default of 1 MB with a 413, which rules out most photos and videos. Raise it in the gateway's nginx configuration, for example to `client_max_body_size 75000000;` to match core.

## Course Archives

A manager can export a course from its page and import one from the course catalog. The archive is a ZIP file with the course, its modules, lessons and exercises in `course.json`, followed by each media file the lessons show as `media/<uuid>`. A `course.json` on its own can be imported too, for a course without media files. An imported course is an unpublished draft. It keeps the uuids from the archive, so importing the same course twice is refused; its media files are stored again under new uuids. `api/src/main/resources/org/openmrs/module/training/schemas/course-archive.schema.json` defines the format of `course.json`. A lesson or exercise that two courses share can therefore come to another server with only one of them; the other course's archive is refused until it gets its own copy with new uuids.

## Development Scripts

`scripts/dev` holds sample courses and scripts for development servers.

- `courses/*.json`: Three full courses: an introduction to OpenMRS, concept dictionary management, and form design
- `test-courses/*.json`: Five small courses that together use every lesson block and exercise type
- `import-courses.sh`: Imports course files and publishes each course
- `truncate-user-data.sql`: Deletes enrollments, progress, attempts and feedback
- `truncate.sql`: Deletes all of the module's data
- `uninstall.sql`: Drops the module's tables and removes its roles, privileges, global properties and Liquibase history; the media files in the application data directory are left for you to delete

To load the sample courses into a running server:

```bash
OPENMRS_URL=http://localhost:8080/openmrs OPENMRS_USER=admin OPENMRS_PASSWORD=... \
  scripts/dev/import-courses.sh scripts/dev/courses/*.json scripts/dev/test-courses/*.json
```

The SQL scripts are for development servers and work only with MySQL. Run them with, for example, `mysql -u openmrs -p openmrs < scripts/dev/truncate.sql`.

## License

This module is licensed under the [Mozilla Public License 2.0](https://www.mozilla.org/en-US/MPL/2.0/) with the [Healthcare Disclaimer](https://openmrs.org/license) that applies to all OpenMRS code. See [LICENSE](LICENSE).

## Author

Akam Qadiri
