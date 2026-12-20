import {readFileSync,writeFileSync} from "node:fs"
import {createHash} from "node:crypto"
const js = readFileSync("xbox.js","utf8").replace(/<\/script/gi,"<\\/script")
const digest = createHash("sha256").update(js).digest("base64")
const html = readFileSync("index.html","utf8").replace("XBOX_DIGEST",digest)
  .replace('<script src="xbox.js"></script>',()=>"<script>"+js+"</script>")
writeFileSync("xbox.html",html+"\n<!--\n"+readFileSync("NOTICE.txt","utf8")+"\n-->\n")
