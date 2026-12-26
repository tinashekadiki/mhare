-- Author: Tinashe K
-- The unique code constraint and the independent owner eligibility trigger remain in force.
DROP TRIGGER trg_protect_programme_identity ON public.programmes;
DROP FUNCTION public.protect_active_programme_identity();
