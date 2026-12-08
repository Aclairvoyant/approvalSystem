<template>
  <div v-if="state === 'error'" class="section-status" role="status">
    <span>{{ label }}加载失败</span>
    <van-button size="mini" plain @click="$emit('retry')">重试</van-button>
  </div>
  <van-loading v-else-if="state === 'loading'" size="16px">{{ label }}加载中</van-loading>
</template>

<script setup lang="ts">
defineProps<{ state: 'loading' | 'ready' | 'error'; label: string }>()
defineEmits<{ retry: [] }>()
</script>

<style scoped>
.section-status {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 6px 0;
  color: var(--ink-2);
  font-size: 13px;
}
</style>
