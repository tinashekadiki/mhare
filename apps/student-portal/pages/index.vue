<script setup lang="ts">
// Author: Tinashe K
import EmhareServiceCardArtwork from "@emhare/portal-shell/components/public/EmhareServiceCardArtwork.vue";
import EmhareGatewayLayout from "@emhare/portal-shell/components/public/EmhareGatewayLayout.vue";
import { mountedPublicPath } from "@emhare/portal-shell/utils/public-path";
import type { PublicCommunicationItem } from "@emhare/portal-shell/types/communications";

definePageMeta({ public: true, ownFooter: true });
const communications = usePublicCommunications();
const {
  data: home,
  pending,
  error,
  refresh,
} = await useAsyncData("public-communications-home", communications.home);
const images = ["student-community", "library-learning", "research-innovation"].map((name) =>
  mountedPublicPath("/images/gateway/" + name + ".webp"),
);
const services = computed(() => home.value?.serviceCards ?? []);
const firstService = ref(0);
const featuredServices = computed(() => {
  const cards = services.value;
  return [...cards.slice(firstService.value), ...cards.slice(0, firstService.value)].slice(0, 3);
});
function moveService(step: number) {
  const count = services.value.length;
  firstService.value = (firstService.value + step + count) % count;
}
const showAllNews = ref(false);
const showAllNotices = ref(false);
const notices = computed(() => home.value?.urgentNotices ?? []);
const news = computed(() => home.value?.latestNews ?? []);
const campaign = computed(() => home.value?.featuredCampaign);
const destinations = {
  NEWS: "news",
  NOTICE: "notices",
  ALERT: "notices",
  EVENT: "events",
  CAMPAIGN: "campaigns",
  LINK: "notices",
  SERVICE_CARD: "notices",
};
function communicationHref(item: PublicCommunicationItem) {
  if ((item.kind === "LINK" || item.kind === "SERVICE_CARD") && item.externalUrl)
    return item.externalUrl;
  return mountedPublicPath("/" + destinations[item.kind] + "/" + item.slug);
}
</script>
<template>
  <EmhareGatewayLayout>
    <template #heading>Your UZ journey <br />starts here</template>
    <template #description>
      Apply to the University of Zimbabwe, register for modules and manage your studies. Find your
      results, fee statements and university notices in eMhare.
    </template>
    <template #important-links>
      <a
        v-for="link in home?.importantLinks"
        :key="link.publicationId"
        :href="communicationHref(link)"
        >{{ link.title }}</a
      >
    </template>
    <div class="wrap content" :aria-busy="pending">
      <div v-if="error" role="status" class="announcement between">
        <p>Public updates are temporarily unavailable. Portal access remains available.</p>
        <button type="button" class="btn" @click="refresh()">Try again</button>
      </div>
      <section v-else-if="campaign" class="announcement between">
        <div>
          <h2>{{ campaign.title }}</h2>
          <p>{{ campaign.summary }}</p>
        </div>
        <a
          class="btn"
          :href="communicationHref(campaign)"
          :aria-label="'Read more about ' + campaign.title"
          >Read more</a
        >
      </section>
      <section
        v-if="services.length"
        aria-label="Featured services"
        aria-roledescription="carousel"
      >
        <div class="track" aria-live="polite">
          <article class="card" v-for="service in featuredServices" :key="service.publicationId">
            <EmhareServiceCardArtwork
              :layout="service.structuredContent[0]!"
              :cover="service.mediaUrl ? mountedPublicPath(service.mediaUrl) : undefined"
            />
            <p>{{ service.summary }}</p>
            <a
              :href="service.externalUrl"
              class="btn"
              :aria-label="'Read more about ' + service.title"
              >Read more</a
            >
          </article>
        </div>
        <div v-if="services.length > 1" class="arrows">
          <button class="circle" aria-label="Previous service" @click="moveService(-1)">
            <UIcon name="i-lucide-arrow-left" /></button
          ><button class="circle" aria-label="Next service" @click="moveService(1)">
            <UIcon name="i-lucide-arrow-right" />
          </button>
        </div>
      </section>
      <section v-if="notices.length" class="notices" id="notices" aria-labelledby="notices-heading">
        <div class="title between">
          <h2 id="notices-heading">Announcements</h2>
          <button
            v-if="notices.length > 5"
            :aria-expanded="showAllNotices"
            @click="showAllNotices = !showAllNotices"
          >
            {{ showAllNotices ? "Show less" : "View all" }}
          </button>
        </div>
        <ul class="list">
          <li
            v-for="item in notices.slice(0, showAllNotices ? notices.length : 5)"
            :key="item.publicationId"
          >
            <a :href="communicationHref(item)"
              ><UIcon class="chevron" name="i-lucide-chevron-right" />{{ item.title }}</a
            >
          </li>
        </ul>
      </section>
      <section v-if="home?.upcomingEvents.length" class="notices" id="events">
        <div class="title"><h2>Upcoming events</h2></div>
        <ul class="list">
          <li v-for="event in home.upcomingEvents" :key="event.publicationId">
            <a :href="communicationHref(event)"
              ><UIcon name="i-lucide-calendar-days" class="chevron" />{{ event.title
              }}<time v-if="event.event" :datetime="event.event.startsAt">{{
                new Date(event.event.startsAt).toLocaleDateString("en-GB", {
                  timeZone: event.event.timezone,
                  dateStyle: "medium",
                })
              }}</time></a
            >
          </li>
        </ul>
      </section>
      <section v-if="news.length" class="latest" id="news" aria-labelledby="news-heading">
        <div class="title between">
          <h2 id="news-heading">Latest news</h2>
          <button
            v-if="news.length > 3"
            :aria-expanded="showAllNews"
            @click="showAllNews = !showAllNews"
          >
            {{ showAllNews ? "Show less" : "View all" }}
          </button>
        </div>
        <div class="news">
          <article
            class="card"
            v-for="(item, index) in news.slice(0, showAllNews ? news.length : 3)"
            :key="item.publicationId"
          >
            <img
              :src="item.mediaUrl ? mountedPublicPath(item.mediaUrl) : images[index % 3]"
              loading="lazy"
              alt=""
            />
            <h3>{{ item.title }}</h3>
            <a
              class="btn"
              :href="communicationHref(item)"
              :aria-label="'Read more about ' + item.title"
              >Read more</a
            >
          </article>
        </div>
      </section>
    </div>
  </EmhareGatewayLayout>
</template>
<style scoped>
h2,
h3 {
  font-weight: bold;
}
a:hover,
button:hover {
  text-decoration: underline;
}
button {
  cursor: pointer;
}
a:focus-visible,
button:focus-visible {
  outline: 3px solid var(--navy);
  outline-offset: 3px;
}
.wrap {
  width: min(100% - 48px, 1296px);
  margin: auto;
}
.between,
.arrows {
  display: flex;
  align-items: center;
}
.between {
  justify-content: space-between;
}
.circle {
  background: white;
  border-radius: 50%;
  border: 1px solid var(--navy);
  display: grid;
  place-items: center;
  width: 36px;
  height: 36px;
  color: var(--navy);
  font-size: 18px;
}
.circle:hover {
  background: var(--navy);
  color: white;
}
.btn {
  display: inline-block;
  color: white;
  background: var(--navy);
  border-radius: 6px;
  padding: 7px 17px;
  line-height: 24px;
  text-align: center;
}
.btn:hover {
  background: #123d8e;
  text-decoration: none;
}
.content {
  display: flow-root;
}
.content > section:first-child:not(.announcement) {
  margin-top: 48px;
}
.content {
  padding-bottom: 64px;
}
.content .latest {
  margin-bottom: 0;
}
.announcement {
  background: #fff9e8;
  color: #1f2e45;
  border-left: 6px solid var(--gold);
  margin: 48px 0;
  border-radius: 8px;
  padding: 28px 48px 28px 42px;
  min-height: 128px;
  gap: 18px;
}
.announcement[role="status"] {
  background: white;
}
.announcement h2 {
  color: var(--navy);
  font-size: 24px;
  margin-bottom: 6px;
}
.btn {
  flex: none;
}
.track,
.news {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 60px;
}
.track {
  padding: 0 16px;
}
.card,
.notices {
  background: white;
  border-radius: 6px;
  box-shadow: 0 2px 5px #00000015;
}
.card {
  padding: 16px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
}
.card p,
.card h3 {
  margin: 16px 0;
  flex: auto;
  font: inherit;
}
.track .card p {
  margin: 16px 16px;
}
.track .card {
  padding-bottom: 32px;
  min-height: 418px;
}
.track .btn {
  margin-left: 16px;
}
.news img {
  display: block;
  position: relative;
  overflow: hidden;
  width: 100%;
  aspect-ratio: 1.79;
  object-fit: cover;
  border-radius: 8px;
}
.arrows {
  justify-content: center;
  gap: 24px;
  margin: 48px 0;
}
.notices {
  padding: 24px 48px 48px;
  color: var(--muted);
}
.title {
  margin-bottom: 20px;
  color: var(--muted);
}
.title h2 {
  color: var(--navy);
  font-size: 27px;
  letter-spacing: -0.6px;
  line-height: 40px;
}
.title button {
  text-transform: uppercase;
  color: var(--navy);
  font-weight: 500;
}
.list a {
  display: flex;
  align-items: baseline;
  width: 100%;
  gap: 12px;
  border-top: 1px solid #dce1e5;
  padding: 8px 12px;
}
.list .chevron {
  align-self: flex-start;
  margin-top: 2px;
  color: #bc8508;
  width: 19px;
  height: 19px;
}
.latest {
  margin: 66px 0 64px;
}
.news {
  gap: 24px;
}
.news img {
  aspect-ratio: 1.753;
}
.news .card {
  padding-bottom: 32px;
}
.notices + .notices {
  margin-top: 36px;
}
.list time {
  margin-left: auto;
  white-space: nowrap;
}
.list .chevron {
  flex: none;
}
@media (max-width: 1150px) {
  .track {
    gap: 24px;
    padding: 0;
  }
  .track .card p,
  .track .btn {
    margin-inline: 0;
  }
  .track .card {
    min-height: 0;
  }
}
@media (max-width: 930px) {
  .track,
  .news {
    gap: 14px;
  }
  .card {
    padding: 12px;
  }
  .notices {
    padding: 24px;
  }
}
@media (max-width: 700px) {
  .wrap {
    width: calc(100% - 32px);
  }
  .announcement {
    margin: 24px 0;
    align-items: flex-start;
    flex-direction: column;
    padding: 20px;
    gap: 12px;
  }
  .announcement h2 {
    font-size: 21px;
  }
  .track,
  .news {
    grid-template-columns: 1fr;
  }
  .track .card:not(:first-child) {
    display: none;
  }
  .track .card,
  .news .card {
    padding: 16px 16px 22px;
  }
  .title h2 {
    font-size: 22px;
  }
  .title button {
    font-size: 13px;
  }
  .notices {
    padding: 16px;
  }
  .list a {
    padding: 10px 0;
    gap: 5px;
  }
  .arrows {
    margin: 22px 0;
  }
  .latest {
    margin-top: 30px;
  }
  .content {
    padding-bottom: 30px;
  }
}
</style>
