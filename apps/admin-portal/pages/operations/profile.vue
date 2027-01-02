<!-- Author: Tinashe K -->
<script setup lang="ts">
import { displayPhone } from "@emhare/portal-shell/utils/phone-number";
defineOptions({ name: "MyProfilePage" });
definePageMeta({ layout: "dashboard" });

type ProfileRoleAssignment = {
  id: string;
  roleCode: string;
  scopes?: string[];
  roleName: string;
  academicUnitId?: string | null;
  startsAt?: string | null;
  endsAt?: string | null;
};

type MyProfile = {
  user: {
    displayName: string;
    email: string;
    phoneNumber?: string | null;
    status: string;
    lastLoginAt?: string | null;
  };
  roleAssignments: ProfileRoleAssignment[];
  authorizationAccess?: {
    grants: Array<{ assignmentId: string; roleCode: string; scopeType: string }>;
  };
  effectivePermissionCodes?: string[];
};

const auth = useEmhareAuth();
const api = useEmhareApi();
const loading = ref(false);
const loadError = ref("");
const profile = ref<MyProfile | null>(
  (auth.currentUserProfile.value as MyProfile | null | undefined) ?? null,
);

const permissionAreaNames: Record<string, string> = {
  ACADEMIC: "Academic Setup",
  ACCOMMODATION: "Accommodation",
  ADMISSIONS: "Admissions",
  ASSESSMENT: "Teaching and Assessment",
  COMMUNICATIONS: "Communications",
  CORE: "Core and Identity",
  DINING: "Dining",
  DOCUMENTS: "Documents and Reporting",
  EXAMS: "Exams and Timetabling",
  FINANCE: "Finance",
  NOTIFICATIONS: "Notifications",
  STUDENT: "Student Records",
};

const initials = computed(() =>
  (profile.value?.user.displayName ?? "")
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0]!.toUpperCase())
    .join(""),
);

const accountDetails = computed(() => {
  const user = profile.value?.user;
  return [
    { label: "Email (sign-in username)", value: user?.email },
    { label: "Phone number", value: displayPhone(user?.phoneNumber) },
    { label: "Account status", value: user ? title(user.status) : null },
    { label: "Last sign-in", value: formatDateTime(user?.lastLoginAt) },
  ];
});

const roles = computed(() => {
  // Migrated assignments keep their IDs. Each approved assignment contributes
  // one grant per permission, sometimes across multiple scopes.
  const rows = new Map<string, ProfileRoleAssignment>();
  for (const assignment of profile.value?.roleAssignments ?? [])
    rows.set(assignment.id, { ...assignment });
  for (const grant of profile.value?.authorizationAccess?.grants ?? []) {
    const row: ProfileRoleAssignment = rows.get(grant.assignmentId) ?? {
      id: grant.assignmentId,
      roleCode: grant.roleCode,
      roleName: title(grant.roleCode),
    };
    const scope =
      grant.scopeType === "INSTITUTION"
        ? "Institution-wide"
        : grant.scopeType === "SELF"
          ? "Own records"
          : title(grant.scopeType);
    row.scopes = [...new Set([...(row.scopes ?? []), scope])];
    rows.set(row.id, row);
  }
  return [...rows.values()].sort((left, right) => left.roleName.localeCompare(right.roleName));
});

const permissionAreas = computed(() => {
  const areas = new Map<string, string[]>();
  for (const code of profile.value?.effectivePermissionCodes ?? []) {
    const areaKey = code.split("_")[0] ?? code;
    const area = permissionAreaNames[areaKey] ?? title(areaKey);
    areas.set(area, [...(areas.get(area) ?? []), permissionLabel(code, areaKey)]);
  }
  return [...areas.entries()]
    .map(([area, labels]) => ({ area, labels: labels.sort() }))
    .sort((left, right) => left.area.localeCompare(right.area));
});

// Passwords are governed by Keycloak, so change them in its account console.
const accountConsoleUrl = computed(() => {
  const env = (import.meta as unknown as { env?: Record<string, string | undefined> }).env;
  const issuer =
    env?.VITE_EMHARE_OIDC_ISSUER ??
    env?.NUXT_PUBLIC_OIDC_ISSUER ??
    "http://localhost:8099/realms/emhare";
  return `${issuer.replace(/\/$/, "")}/account`;
});

onMounted(loadProfile);

async function loadProfile() {
  loading.value = true;
  loadError.value = "";
  try {
    profile.value = await api.request<MyProfile>("/api/core/me");
  } catch (error) {
    loadError.value = api.errorMessage(error);
  } finally {
    loading.value = false;
  }
}

function permissionLabel(code: string, areaKey: string) {
  return title(code.slice(areaKey.length + 1) || code);
}

function title(value: string) {
  return value
    .toLowerCase()
    .split("_")
    .filter(Boolean)
    .map((word, index) => (index === 0 ? word[0]!.toUpperCase() + word.slice(1) : word))
    .join(" ");
}

function formatDateTime(value?: string | null) {
  return value ? new Date(value).toLocaleString() : null;
}

function roleScope(assignment: ProfileRoleAssignment) {
  if (assignment.scopes?.length) return assignment.scopes.join(" · ");
  return assignment.academicUnitId ? "Scoped to an academic unit" : "Institution-wide";
}

function roleDates(assignment: ProfileRoleAssignment) {
  const from = assignment.startsAt
    ? `From ${new Date(assignment.startsAt).toLocaleDateString()}`
    : "";
  const until = assignment.endsAt
    ? `until ${new Date(assignment.endsAt).toLocaleDateString()}`
    : "";
  return [from, until].filter(Boolean).join(" ");
}
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <UDashboardToolbar class="emhare-workspace-masthead">
        <template #left>
          <div class="flex items-center gap-2">
            <UIcon name="i-lucide-circle-user-round" class="size-5 text-muted" />
            <span class="font-semibold text-highlighted">My profile</span>
          </div>
        </template>
        <template #right>
          <UButton
            icon="i-lucide-refresh-cw"
            label="Refresh"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="loadProfile"
          />
        </template>
      </UDashboardToolbar>
    </template>

    <template #body>
      <div class="min-w-0 space-y-3" data-testid="my-profile">
        <UAlert
          v-if="loadError"
          color="error"
          variant="soft"
          icon="i-lucide-circle-alert"
          title="Your profile could not be refreshed"
          :description="loadError"
        />

        <UCard v-if="profile">
          <div class="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
            <div class="flex items-center gap-4">
              <span
                class="grid size-14 shrink-0 place-items-center rounded-full bg-primary/10 text-lg font-semibold text-primary"
                aria-hidden="true"
              >
                {{ initials }}
              </span>
              <div class="min-w-0">
                <h1 class="truncate text-xl font-semibold text-highlighted">
                  {{ profile.user.displayName }}
                </h1>
                <p class="truncate text-sm text-muted">{{ profile.user.email }}</p>
              </div>
            </div>
            <UBadge
              :label="title(profile.user.status)"
              :color="profile.user.status === 'ACTIVE' ? 'success' : 'warning'"
              variant="soft"
              class="self-start sm:self-center"
            />
          </div>
        </UCard>

        <div v-if="profile" class="grid gap-6 lg:grid-cols-2">
          <UCard>
            <template #header>
              <h2 class="font-semibold text-highlighted">Account details</h2>
              <p class="text-sm text-muted">
                Your administrator maintains these details. Ask them if something is wrong.
              </p>
            </template>
            <EmhareDescriptionList :items="accountDetails" />
          </UCard>

          <UCard>
            <template #header>
              <h2 class="font-semibold text-highlighted">Sign-in and security</h2>
              <p class="text-sm text-muted">
                You sign in with your email. Passwords are managed in your identity account.
              </p>
            </template>
            <UButton
              :to="accountConsoleUrl"
              target="_blank"
              icon="i-lucide-key-round"
              trailing-icon="i-lucide-external-link"
              label="Change password"
              color="neutral"
              variant="outline"
            />
          </UCard>
        </div>

        <UCard v-if="profile">
          <template #header>
            <h2 class="font-semibold text-highlighted">My roles</h2>
            <p class="text-sm text-muted">The roles that decide what you can see and do.</p>
          </template>
          <p v-if="!roles.length" class="text-sm text-muted">No roles are assigned to you yet.</p>
          <ul v-else class="divide-y divide-default" data-testid="my-profile-roles">
            <li
              v-for="assignment in roles"
              :key="assignment.id"
              class="flex flex-col gap-1 py-3 first:pt-0 last:pb-0 sm:flex-row sm:items-center sm:justify-between"
            >
              <div>
                <p class="font-medium text-highlighted">{{ assignment.roleName }}</p>
                <p class="text-sm text-muted">{{ roleScope(assignment) }}</p>
              </div>
              <span v-if="roleDates(assignment)" class="text-sm text-muted">
                {{ roleDates(assignment) }}
              </span>
            </li>
          </ul>
        </UCard>

        <UCard v-if="profile">
          <template #header>
            <h2 class="font-semibold text-highlighted">What I can do</h2>
            <p class="text-sm text-muted">Permissions you receive from your roles, by area.</p>
          </template>
          <p v-if="!permissionAreas.length" class="text-sm text-muted">
            You have no permissions yet.
          </p>
          <div v-else class="space-y-4" data-testid="my-profile-permissions">
            <div v-for="group in permissionAreas" :key="group.area">
              <p class="mb-2 text-sm font-medium text-highlighted">{{ group.area }}</p>
              <div class="flex flex-wrap gap-2">
                <UBadge
                  v-for="label in group.labels"
                  :key="label"
                  :label="label"
                  color="neutral"
                  variant="soft"
                />
              </div>
            </div>
          </div>
        </UCard>

        <div v-if="!profile && loading" class="space-y-4">
          <USkeleton class="h-24 w-full" />
          <USkeleton class="h-48 w-full" />
        </div>
      </div>
    </template>
  </UDashboardPanel>
</template>
