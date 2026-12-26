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

test("subtitle styles reset on the next update and cannot inject CSS",()=>{
  const cap={style:{}}
  let expiry
  const source=script.slice(script.indexOf("function color("),script.indexOf("function lan("))
  const draw=new Script(source+";draw").runInNewContext({
    cap,timer:null,clearTimeout(){},setTimeout(_,delay){expiry=delay}
  })
  draw({text:"Câu mới",style:{position:1,bold:false,handwriting:true}})
  assert.equal(cap.style.top,"50%")
  assert.equal(cap.style.fontWeight,"normal")
  assert.equal(cap.style.fontFamily,"cursive")
  assert.equal(expiry,8000)
  draw({text:"Câu sau",style:{position:"top",color:"invalid"}})
  assert.equal(cap.style.bottom,"9%")
  assert.equal(cap.style.transform,"none")
  assert.equal(cap.style.fontFamily,"sans-serif")
  assert.equal(cap.style.color,"#FFFFFF")
  assert.equal(cap.style.border,"none")
})

test("all 10 TV subtitle themes apply safely and audioOnly hides text",()=>{
  const cap={style:{}}
  const source=script.slice(script.indexOf("function color("),script.indexOf("function lan("))
  const draw=new Script(source+";draw").runInNewContext({
    cap,timer:null,clearTimeout(){},setTimeout(){}
  })
  for(let t=1;t<=10;t++){
    draw({text:"Xin chào",style:{theme:t}})
    assert.notEqual(cap.style.background,"transparent","theme "+t)
    assert.equal(cap.textContent,"Xin chào")
  }
  draw({text:"Inject",style:{theme:"1;background:url(evil)"}})
  assert.equal(cap.style.background,"transparent")
  assert.equal(cap.style.border,"none")
  draw({text:"Chỉ nghe",style:{theme:8,audioOnly:true}})
  assert.equal(cap.textContent,"")
  assert.equal(cap.style.background,"transparent")
})

test("pairing QR encodes only the numeric confirmation code",()=>{
  const factory=new Script(script.slice(script.indexOf("var qrcode="))+";qrcode").runInNewContext()
  const qr=factory(1,"M")
  qr.addData("01234567","Numeric")
  qr.make()
  assert.equal(qr.getModuleCount(),21)
  assert.match(qr.createSvgTag(6,24),/<svg/)
  assert.match(script,/qr.addData\(data.code,'Numeric'\)/)
})
