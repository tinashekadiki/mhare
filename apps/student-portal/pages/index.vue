<script setup lang="ts">
// Author: Tinashe K
import EmhareGatewayMasthead from "@emhare/portal-shell/components/public/EmhareGatewayMasthead.vue";
import { mountedPublicPath } from "@emhare/portal-shell/utils/public-path";
import { portalDestinationUrl } from "@emhare/portal-shell/utils/portal-routing";
import type { PublicCommunicationItem } from "@emhare/portal-shell/types/communications";

definePageMeta({ public: true, ownFooter: true });
const communications = usePublicCommunications();
const {
  data: home,
  pending,
  error,
  refresh,
} = await useAsyncData("public-communications-home", communications.home);
const university = "https://www.uz.ac.zw/index.php/";
const students = university + "current-students/";
const records = students + "student-records/";
const terms = mountedPublicPath("/information/terms");
const privacy = mountedPublicPath("/information/privacy");
const wordmark = mountedPublicPath("/images/brand/emhare-wordmark-blue-gold.png");
const images = [
  "student-community",
  "library-learning",
  "research-innovation",
  "student-laptop",
].map((name) => mountedPublicPath("/images/gateway/" + name + ".webp"));
const services = [
  {
    title: "Registration",
    image: images[3],
    label: "REGISTER",
    caption: "at UZ",
    body: "Find the registration requirements and steps for the new academic year at UZ.",
    href: records + "registration",
  },
  {
    title: "Examinations",
    image: images[1],
    body: "View your examination timetable and check what to bring on the day of your exam.",
    href: records + "examinations",
  },
  {
    title: "Applications",
    image: images[2],
    label: "APPLY",
    caption: "to UZ",
    body: "Explore available programmes and find out how to apply to the University of Zimbabwe.",
    href: portalDestinationUrl("applicant"),
  },
  {
    title: "Graduation",
    image: images[0],
    body: "Check graduation requirements, ceremony arrangements and how to collect your certificate.",
    href: records + "graduations",
  },
];
const firstService = ref(0);
const featuredServices = computed(() =>
  [...services.slice(firstService.value), ...services.slice(0, firstService.value)].slice(0, 3),
);
function moveService(step: number) {
  firstService.value = (firstService.value + step + services.length) % services.length;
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
};
function communicationHref(item: PublicCommunicationItem) {
  if (item.kind === "LINK" && item.externalUrl) return item.externalUrl;
  return mountedPublicPath("/" + destinations[item.kind] + "/" + item.slug);
}
const sampleContent = computed(() =>
  [...notices.value, ...news.value, campaign.value].some((item) => item?.slug.startsWith("demo-")),
);
</script>
<template>
  <div class="gateway">
    <EmhareGatewayMasthead />
    <main>
      <section class="hero" :style="{ '--hero-image': 'url(' + images[3] + ')' }">
        <div class="wrap">
          <h1>Your UZ journey <br />starts here</h1>
          <p>
            Apply to the University of Zimbabwe, register for modules and manage your studies. Find
            your results, fee statements and university notices in eMhare.
          </p>
        </div>
      </section>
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
        <section aria-label="Featured services" aria-roledescription="carousel">
          <div class="track" aria-live="polite">
            <article class="card" v-for="service in featuredServices" :key="service.title">
              <div class="photo">
                <img :src="service.image" alt="" />
                <span
                  v-if="service.label"
                  class="badge"
                  :class="{ gold: service.title === 'Applications' }"
                  ><img :src="wordmark" alt="" />{{ service.label
                  }}<small>{{ service.caption }}</small></span
                ><span v-else class="ribbon">{{ service.title }}</span>
              </div>
              <p>{{ service.body }}</p>
              <a :href="service.href" class="btn" :aria-label="'Read more about ' + service.title"
                >Read more</a
              >
            </article>
          </div>
          <div class="arrows">
            <button class="circle" aria-label="Previous service" @click="moveService(-1)">
              <UIcon name="i-lucide-arrow-left" /></button
            ><button class="circle" aria-label="Next service" @click="moveService(1)">
              <UIcon name="i-lucide-arrow-right" />
            </button>
          </div>
        </section>
        <section
          v-if="notices.length"
          class="notices"
          id="notices"
          aria-labelledby="notices-heading"
        >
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
    </main>
    <footer>
      <div class="wrap foot">
        <div class="logo">
          <img :src="wordmark" alt="eMhare" /><img
            :src="mountedPublicPath('/images/brand/university-of-zimbabwe-logo.png')"
            alt="University of Zimbabwe"
          />
        </div>
        <div>
          <h3>Important links</h3>
          <a :href="students + 'student-affairs/ordinance30'">Student regulations</a
          ><a :href="terms">Terms and conditions</a><a :href="privacy">Privacy policy</a
          ><a
            v-for="link in home?.importantLinks"
            :key="link.publicationId"
            :href="communicationHref(link)"
            >{{ link.title }}</a
          >
        </div>
        <div>
          <h3>Find it fast</h3>
          <a :href="mountedPublicPath('/information/student-email')">Student email</a
          ><a :href="portalDestinationUrl('applicant') + '#how-to-apply'">How to apply</a
          ><a :href="students + 'undergraduates/fees'">Fees and payments</a
          ><a :href="students + 'student-affairs/student-residential-services'">Accommodation</a>
        </div>
        <div>
          <h3>University of Zimbabwe</h3>
          <a href="https://www.uz.ac.zw/">www.uz.ac.zw</a>
          <h3>News</h3>
          <a :href="university + 'news/uz-main-news'">News and events</a>
        </div>
      </div>
      <div class="base">
        <div class="wrap row">
          © {{ new Date().getFullYear() }} University of Zimbabwe
          <a :href="terms">• &nbsp; Terms and conditions</a><a :href="privacy">• &nbsp; Privacy</a
          ><small v-if="sampleContent">TEST · Sample content</small>
        </div>
      </div>
    </footer>
  </div>
</template>
<style scoped>
.gateway {
  --navy: #001f6e;
  --gold: #cb920e;
  --muted: #565656;
  min-height: 100vh;
  background: #ededed;
  color: #212529;
  font:
    16px/1.5 "Helvetica Neue",
    Arial,
    sans-serif;
  overflow-wrap: anywhere;
}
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
  outline: 3px solid #2484ea;
  outline-offset: 3px;
}
.wrap {
  width: min(100% - 48px, 1296px);
  margin: auto;
}
.row,
.between,
.logo,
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
.hero {
  position: relative;
  isolation: isolate;
  color: #052556;
  background: #c8d4db;
  overflow: hidden;
}
.hero .wrap {
  height: clamp(325px, 22.62vw, 470px);
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding-left: 36px;
}
.hero:after,
.hero:before {
  position: absolute;
  inset: 0;
  content: "";
  z-index: -1;
}
.hero:before {
  background: var(--hero-image) center 51% / cover;
}
.hero:after {
  background: linear-gradient(90deg, #bbcbd4f2, #dce4ecd9 27%, #edf1f400 50%);
}
h1 {
  font-size: 41px;
  font-weight: 700;
  letter-spacing: 0.1px;
  line-height: 1.16;
}
.hero p {
  font-size: 23px;
  line-height: 1.25;
  font-weight: 300;
  margin-top: 21px;
  max-width: 395px;
}
.announcement {
  background: var(--gold);
  color: #081b45;
  margin: 48px 0;
  border-radius: 8px;
  padding: 28px 48px;
  min-height: 128px;
  gap: 18px;
}
.announcement h2 {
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
.photo,
.news img {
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
  color: #976b00;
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
  background: #daa018e8;
  color: #091f54;
  font-size: 5cqw;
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
  font-size: 27px;
  letter-spacing: -0.6px;
  line-height: 40px;
}
.title button {
  text-transform: uppercase;
  color: #906500;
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
.logo {
  gap: 15px;
}
.logo img {
  width: auto;
  height: 44px;
}
.logo img + img {
  height: 72px;
  order: 2;
}
.logo:before {
  content: "";
  width: 1px;
  height: 50px;
  background: #acb4c3;
  order: 1;
}
footer {
  background: white;
  color: #333;
}
.foot {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  padding: 48px 0;
  min-height: 240px;
}
.foot .logo {
  height: 80px;
  margin-top: -12px;
  margin-bottom: 18px;
}
.foot > div + div {
  border-left: 1px solid var(--gold);
  padding: 0 12px;
}
.foot h3 {
  font-size: 20px;
  color: #906500;
  margin-bottom: 7px;
}
.foot a {
  display: block;
  margin-bottom: 16px;
}
.base {
  background: #303030;
  color: white;
  padding: 25px 0;
}
.base .row {
  gap: 20px;
  flex-wrap: wrap;
}
.base small {
  margin-left: auto;
  color: #eee;
  font-size: 13px;
}
@media (max-width: 1150px) {
  .track {
    gap: 24px;
    padding: 0;
  }
  .foot {
    grid-template-columns: 1.4fr 1fr 1fr 1fr;
  }
  .hero .wrap {
    padding-left: 12px;
  }
  .hero:after {
    background: linear-gradient(90deg, #c2d2dcfa, #e6ecf4df 38%, transparent 67%);
  }
  .hero p {
    font-size: 21px;
    max-width: 41vw;
  }
  h1 {
    font-size: 36px;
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
  .foot {
    grid-template-columns: 1fr 1fr;
    gap: 25px;
  }
  .card {
    padding: 12px;
  }
  .hero p {
    max-width: 46vw;
  }
  .notices {
    padding: 24px;
  }
  .foot > div:nth-child(3) {
    border-left: 0;
    padding-left: 0;
  }
}
@media (max-width: 700px) {
  .wrap {
    width: calc(100% - 32px);
  }
  .hero .wrap {
    height: 325px;
    padding: 20px 0;
    justify-content: flex-end;
  }
  .hero:before {
    background-position: 70% top;
    background-size: auto 68%;
    background-repeat: no-repeat;
  }
  .hero:after {
    background: linear-gradient(0deg, #dce6ef 0%, #dce6ef 35%, transparent 62%);
  }
  h1 {
    font-size: 26px;
  }
  h1 br {
    display: none;
  }
  .hero p {
    font-size: 16px;
    margin-top: 9px;
    max-width: 95%;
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
  .news,
  .foot {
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
  .foot {
    padding: 28px 0;
    gap: 12px;
  }
  .foot > div + div {
    border: 0;
    padding: 0;
  }
  .foot a {
    margin-bottom: 10px;
  }
  .base small {
    margin: 0;
  }
  .base .row {
    gap: 10px;
    font-size: 14px;
  }
}
@media (max-width: 375px) {
  .hero .wrap {
    height: 355px;
  }
  .hero:after {
    background: linear-gradient(0deg, #dce6ef 0%, #dce6ef 41%, transparent 67%);
  }
}
</style>
