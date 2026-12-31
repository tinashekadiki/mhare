<script setup lang="ts">
// Author: Tinashe K
import type { StructuredContentBlock } from "../../types/communications";
import { publicGatewayUrl } from "../../utils/portal-routing";
import { mountedPublicPath } from "../../utils/public-path";
defineProps<{ layout: StructuredContentBlock; cover?: string }>();
const imageRoot = publicGatewayUrl() + "images/gateway/";
const wordmark = mountedPublicPath("/images/brand/emhare-wordmark-blue-gold.png");
</script>
<template>
  <div class="photo">
    <img :src="cover || imageRoot + layout.image + '.webp'" alt="" />
    <span v-if="layout.style === 'ribbon'" class="ribbon">{{ layout.label }}</span>
    <span v-else class="badge" :class="{ gold: layout.style === 'gold' }"
      ><img :src="wordmark" alt="" />{{ layout.label }}<small>{{ layout.caption }}</small></span
    >
  </div>
</template>
<style scoped>
.photo {
  --navy: #001f6e;
  font-family: "Helvetica Neue", Arial, sans-serif;
  display: block;
  position: relative;
  overflow: hidden;
  width: 100%;
  aspect-ratio: 1.79;
  object-fit: cover;
  border-radius: 8px;
}
.photo > img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.photo {
  container-type: inline-size;
}
.badge {
  position: absolute;
  left: 13%;
  top: 9%;
  width: 46%;
  aspect-ratio: 1;
  display: grid;
  place-content: center;
  text-align: center;
  border: 5.4cqw solid var(--navy);
  box-shadow:
    0 7px 18px #0004,
    inset 0 0 0 1.4cqw white;
  background: #f6f6f6;
  border-radius: 50%;
  font-size: 6cqw;
  font-weight: 900;
  letter-spacing: -0.18cqw;
  line-height: 1;
  color: var(--navy);
}
.badge img {
  width: 18cqw;
  margin: 0 auto 1.5cqw;
}
.badge small {
  font-size: 4.7cqw;
  color: #795200;
  margin-top: 1cqw;
}
.gold {
  border-color: #bc8308;
}
.ribbon {
  position: absolute;
  right: -3%;
  top: -12%;
  padding: 12% 12% 9%;
  border-radius: 0 0 50% 55%;
  font-weight: 800;
  background: #001f6e;
  border-bottom: 3px solid #cb920e;
  color: white;
  max-width: 100%;
  overflow-wrap: anywhere;
  font-size: 5cqw;
}
</style>
