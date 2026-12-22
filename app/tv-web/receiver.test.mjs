import test from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { Script } from "node:vm"

const html = readFileSync(new URL("./index.html",import.meta.url),"utf8")
const script = html.split("<script>")[1].split("</script>")[0]
new Script(script)
const pure = script.slice(script.indexOf("function lan("),script.indexOf("function request("))
const lan = new Script(pure+";lan").runInNewContext()

test("TV address accepts canonical private IPv4 and an explicit port",()=>{
  for(const url of ["10.0.0.2:80","172.16.0.1:65535","172.31.255.2:8765","192.168.1.2:1"])
    assert.equal(lan("http://"+url),true,url)
})

test("TV address rejects public, ambiguous and malformed destinations",()=>{
  for(const url of ["https://192.168.1.2:80","http://127.0.0.1:80","http://172.15.1.2:80",
    "http://172.32.1.1:80","http://10.0.01.2:80","http://192.168.1.256:80",
    "http://192.168.1.2:0","http://10.1.1.1:65536","http://10.1.2.3:80@outside.example",
    "http://10.0.0.1:80/path","http://10.0.0.1:80?session=x","http://10.1.1.1"])
    assert.equal(lan(url),false,url)
})
