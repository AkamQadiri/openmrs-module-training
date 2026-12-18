-- Disable foreign key checks temporarily
SET FOREIGN_KEY_CHECKS = 0;

-- Drop all tables created by the module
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
DROP TABLE IF EXISTS training_course;

-- Remove roles created by the module
DELETE FROM role_privilege WHERE role IN ('Training: Student', 'Training: Instructor', 'Training: Analyst');
DELETE FROM user_role WHERE role IN ('Training: Student', 'Training: Instructor', 'Training: Analyst');
DELETE FROM role WHERE role IN ('Training: Student', 'Training: Instructor', 'Training: Analyst');
DELETE FROM role_role WHERE child_role IN ('Training: Student', 'Training: Instructor', 'Training: Analyst');

-- Remove privileges created by the module
DELETE FROM role_privilege WHERE privilege IN (
    'Get Training Courses',
    'Manage Training Courses',
    'Take Training Courses',
    'View Training Analytics'
);
DELETE FROM privilege WHERE privilege IN (
    'Get Training Courses',
    'Manage Training Courses',
    'Take Training Courses',
    'View Training Analytics'
);

-- Remove the training media concept (if it exists)
-- First remove any observations using this concept
DELETE FROM obs WHERE concept_id = (
    SELECT concept_id FROM concept WHERE uuid = 'f3baadcf-d39c-4446-811f-c4542832db60'
);

-- Remove concept name
DELETE FROM concept_name WHERE concept_id = (
    SELECT concept_id FROM concept WHERE uuid = 'f3baadcf-d39c-4446-811f-c4542832db60'
);

-- Remove concept description
DELETE FROM concept_description WHERE concept_id = (
    SELECT concept_id FROM concept WHERE uuid = 'f3baadcf-d39c-4446-811f-c4542832db60'
);

-- Remove the concept itself
DELETE FROM concept_complex WHERE concept_id = (
    SELECT concept_id FROM concept WHERE uuid = 'f3baadcf-d39c-4446-811f-c4542832db60'
);
DELETE FROM concept WHERE uuid = 'f3baadcf-d39c-4446-811f-c4542832db60';

-- Remove liquibase changelog entries to allow clean reinstall
DELETE FROM liquibasechangelog WHERE id LIKE 'training-%';

-- Remove the module's global properties
DELETE FROM global_property WHERE property LIKE 'training.%';

-- Re-enable foreign key checks
SET FOREIGN_KEY_CHECKS = 1;