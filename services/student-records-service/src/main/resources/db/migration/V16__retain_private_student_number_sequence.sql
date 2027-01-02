-- Author: Tinashe K
-- Earlier reservations keep their original numbers and have no recorded allocation metadata.
ALTER TABLE student_number_reservations
    ADD COLUMN number_prefix varchar(12),
    ADD COLUMN cohort_year integer,
    ADD COLUMN allocation_sequence bigint,
    ADD CONSTRAINT ck_student_number_allocation CHECK (
        num_nonnulls(number_prefix, cohort_year, allocation_sequence) IN (0, 3)
        AND allocation_sequence >= 0
    ),
    ADD CONSTRAINT uk_student_number_allocation UNIQUE (number_prefix, cohort_year, allocation_sequence);

ALTER TABLE student_number_reservations_aud
    ADD COLUMN number_prefix varchar(12),
    ADD COLUMN cohort_year integer,
    ADD COLUMN allocation_sequence bigint;
