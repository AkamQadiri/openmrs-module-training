-- Removes the training module's tables and data from a development server, so that the module can be
-- installed again from scratch. MySQL only; not for production servers.

-- Lets the tables be dropped and the rows deleted regardless of the foreign keys between them.
SET FOREIGN_KEY_CHECKS = 0;

DROP TABLE IF EXISTS training_completion;
DROP TABLE IF EXISTS training_course_feedback;
DROP TABLE IF EXISTS training_exercise_attempt;
DROP TABLE IF EXISTS training_course_enrollment;
DROP TABLE IF EXISTS training_exercise_name;
DROP TABLE IF EXISTS training_exercise;
DROP TABLE IF EXISTS training_lesson_description;
DROP TABLE IF EXISTS training_lesson_name;
DROP TABLE IF EXISTS training_lesson;
DROP TABLE IF EXISTS training_module_progress;
DROP TABLE IF EXISTS training_course_module;
DROP TABLE IF EXISTS training_course_description;
DROP TABLE IF EXISTS training_course_name;
DROP TABLE IF EXISTS training_course_category_course;
DROP TABLE IF EXISTS training_course_category;
DROP TABLE IF EXISTS training_course;
-- The media files stay in the training/media folder of the application data directory; delete it by hand.
DROP TABLE IF EXISTS training_media;

DELETE FROM role_privilege WHERE role IN ('Training: Student', 'Training: Instructor', 'Training: Analyst');
DELETE FROM user_role WHERE role IN ('Training: Student', 'Training: Instructor', 'Training: Analyst');
DELETE FROM role WHERE role IN ('Training: Student', 'Training: Instructor', 'Training: Analyst');
DELETE FROM role_role WHERE child_role IN ('Training: Student', 'Training: Instructor', 'Training: Analyst');

DELETE FROM role_privilege WHERE privilege IN (
    'Get Training Courses',
    'Manage Training Courses',
    'Purge Training Courses',
    'Take Training Courses',
    'View Training Analytics'
);
DELETE FROM privilege WHERE privilege IN (
    'Get Training Courses',
    'Manage Training Courses',
    'Purge Training Courses',
    'Take Training Courses',
    'View Training Analytics'
);

-- Without its changesets in the history, Liquibase creates the tables again when the module is installed.
DELETE FROM liquibasechangelog WHERE id LIKE 'training-%';

DELETE FROM scheduler_task_config WHERE name = 'Training: Retakes';

DELETE FROM global_property WHERE property LIKE 'training.%';

SET FOREIGN_KEY_CHECKS = 1;
