// Offline only. Supply the cached official Node SDK 2.9.0 on NODE_PATH.
const sdk = require("cloudinary").v2;
const assert = require("node:assert/strict");
assert.equal(require("cloudinary/package.json").version, "2.9.0");
sdk.config({cloud_name:"example",api_key:"123",api_secret:"test-only",signature_algorithm:"sha256",analytics:false});
const signed = {type:"authenticated", version:123, secure:true, sign_url:true};
const image = (width, format, crop, version=123) => sdk.url("gg_example", {
  ...signed, version, width, fetch_format:format, quality:"auto:good", crop,
  ...(crop==="fill" && {gravity:"auto", height:width})
});
const vectors = {
  jpeg:image(320,"jpg","limit"),
  webp:image(640,"webp","limit"),
  square:image(256,"webp","fill"),
  avatar:image(256,"jpg","fill"),
  version:image(320,"jpg","limit",124),
  raw:sdk.url("gg_doc_example.bin",{...signed,resource_type:"raw"})
};
process.stdout.write(JSON.stringify(vectors,null,2)+"\n");
