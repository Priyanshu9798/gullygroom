import assert from "node:assert/strict";
import test from "node:test";
import { route, responsePolicy, upstreamDeadline } from "./edge-policy.mjs";
const url = new URL("https://site.invalid/assets/index-abcdefgh.js");
const target = new URL("https://static.invalid/assets/index-abcdefgh.js");
const check = (status, headers = {}, api = false) =>
  responsePolicy(url, target, new Response(null,{status,headers}),api);
test("public health allowlist",()=>{
  assert.equal(route("/api/v1/shops","GET"),"backend");
  assert.equal(route("/actuator/health/liveness","HEAD"),"backend");
  assert.equal(route("/actuator/health","POST"),"deny");
  assert.equal(route("/actuator/env","GET"),"deny");
  assert.equal(route("/assets/x","GET"),"frontend");
});
test("cookies, HTML, private data and errors",()=>{
  const upstream={"cache-control":"public, max-age=31536000","set-cookie":"fixture"};
  const asset=check(200,upstream);
  assert.equal(asset.get("cache-control"),"private, max-age=31536000, immutable");
  assert.equal(asset.has("set-cookie"),false);
  assert.equal(check(200,{...upstream,"content-type":"text/html"}).get("cache-control"),"private, no-cache");
  assert.equal(check(200,upstream,true).get("cache-control"),"no-store");
  assert.equal(check(200,upstream,true).has("set-cookie"),true);
  for(const status of [401,404,500,503]) assert.equal(check(status,upstream).get("cache-control"),"no-store");
});
test("same origin redirects only",()=>{
  assert.equal(check(302,{location:"/login"}).get("location"),"https://site.invalid/login");
  assert.throws(()=>check(302,{location:"https://other.invalid"}));
});
test("bounded deadline",async()=>{
  const signal=upstreamDeadline(5);
  await new Promise(resolve=>setTimeout(resolve,25));
  assert.equal(signal.aborted,true);
});
