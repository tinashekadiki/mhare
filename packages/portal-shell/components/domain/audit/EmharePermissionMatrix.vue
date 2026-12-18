<script setup lang="ts">
const props = defineProps<{
  roles: string[];
  permissions: Array<{ code: string; label: string; roles: string[] }>;
}>();
const permissionRows = computed(() =>
  props.permissions.map((permission) => ({
    ...permission,
    ...Object.fromEntries(
      props.roles.map((role, index) => [
        "role" + index,
        permission.roles.includes(role) ? "Yes" : "No",
      ]),
    ),
  })),
);
</script>

<template>
  <EmharePaginatedTable
    :data="permissionRows"
    :query-fields="{ label: ['label', 'code'] }"
    :columns="[
      { accessorKey: 'label', header: 'Permission' },
      ...roles.map((role, index) => ({ accessorKey: 'role' + index, header: role })),
    ]"
    ><template #label-cell="{ row: { original: permission } }">
      <p class="font-medium text-highlighted">{{ permission.label }}</p>
      <p class="text-xs text-muted">{{ permission.code }}</p>
    </template>
    <template
      v-for="(role, index) in roles"
      #[`role${index}-cell`]="{ row: { original: permission } }"
    >
      <UIcon
        :name="permission.roles.includes(role) ? 'i-lucide-check' : 'i-lucide-minus'"
        class="mx-auto size-4"
        :class="permission.roles.includes(role) ? 'text-success' : 'text-muted'"
      /> </template
  ></EmharePaginatedTable>
</template>
