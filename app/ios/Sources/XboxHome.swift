import Foundation

@MainActor final class XboxHome {
    typealias Object = [String:Any]
    typealias Result = (Int,Object)
    private struct Failure: Error { let status:Int }
    private let login: XboxSignIn
    private let client: URLSession
    private var origin = ""
    private var ticket = ""
    private var listed = Set<String>()
    private var path: String?
    private var starting = false
    private var cancelledStart = false
    private var closed = false

    init(_ login: XboxSignIn) {
        self.login = login
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.urlCache = nil
        client = URLSession(configuration:config,delegate:NoRedirect(),delegateQueue:nil)
    }

    private func fetch(_ url: String, method: String = "POST", body: Object? = nil,
                       bearer: String? = nil, xbl: Bool = false) async throws -> Result {
        guard let target = URL(string:url), target.scheme == "https",
              target.host?.hasSuffix(".xboxlive.com") == true else { throw Failure(status:400) }
        var req = URLRequest(url:target,timeoutInterval:15)
        req.httpMethod = method
        req.setValue("application/json",forHTTPHeaderField:"Accept")
        if let bearer { req.setValue("Bearer " + bearer,forHTTPHeaderField:"Authorization") }
        if xbl { req.setValue("1",forHTTPHeaderField:"x-xbl-contract-version") }
        if let body {
            req.setValue("application/json",forHTTPHeaderField:"Content-Type")
            req.httpBody = try JSONSerialization.data(withJSONObject:body)
        }
        let (bytes,reply) = try await client.data(for:req)
        guard let http = reply as? HTTPURLResponse else { throw Failure(status:502) }
        guard (200..<300).contains(http.statusCode) else { throw Failure(status:http.statusCode) }
        guard !bytes.isEmpty, http.statusCode != 204 else { return (http.statusCode,[:]) }
        guard bytes.count < 1_000_000 else { throw Failure(status:502) }
        let record = (try? JSONSerialization.jsonObject(with:bytes)) as? Object
        return (http.statusCode,record ?? [:])
    }

    private func authorize() async throws {
        guard !login.access.isEmpty else { throw Failure(status:401) }
        let user = try await fetch("https://user.auth.xboxlive.com/user/authenticate",body:[
            "Properties":["AuthMethod":"RPS","RpsTicket":"d=" + login.access,"SiteName":"user.auth.xboxlive.com"],
            "RelyingParty":"http://auth.xboxlive.com","TokenType":"JWT"],xbl:true)
        guard !closed, let token = user.1["Token"] as? String else { throw Failure(status:401) }
        let properties: Object = ["SandboxId":"RETAIL","UserTokens":[token]]
        let xsts = try await fetch("https://xsts.auth.xboxlive.com/xsts/authorize",body:[
            "Properties":properties,"RelyingParty":"http://gssv.xboxlive.com/","TokenType":"JWT"],xbl:true)
        guard !closed, let assertion = xsts.1["Token"] as? String else { throw Failure(status:403) }
        let stream = try await fetch("https://xhome.gssv-play-prod.xboxlive.com/v2/login/user",
                                     body:["token":assertion,"offeringId":"xhome"])
        guard !closed, let value = stream.1["gsToken"] as? String, !value.isEmpty,
              let settings = stream.1["offeringSettings"] as? Object,
              let regions = settings["regions"] as? [Object],
              let region = regions.first(where:{ $0["isDefault"] as? Bool == true }),
              let address = region["baseUri"] as? String,
              let parts = URLComponents(string:address), parts.scheme == "https",
              parts.user == nil, parts.password == nil, parts.port == nil || parts.port == 443,
              parts.query == nil, parts.fragment == nil, ["","/"].contains(parts.path),
              let host = parts.host?.lowercased(),
              host.range(of:#"\A(?:[a-z0-9-]+\.)+xboxlive\.com\z"#,options:.regularExpression) != nil
        else { throw Failure(status:502) }
        ticket = value
        origin = "https://" + host
    }

    private func run(_ op:String, _ body:Object) async throws -> Result {
        guard !closed else { throw Failure(status:410) }
        if op == "consoles" || op == "start" {
            guard !starting, path == nil else { throw Failure(status:409) }
            starting = true
            cancelledStart = false
            defer {
                starting = false
                if closed { client.finishTasksAndInvalidate() }
            }
            if op == "consoles" {
                listed.removeAll()
                try await authorize()
                let (status,reply) = try await fetch(origin+"/v6/servers/home",method:"GET",bearer:ticket)
                guard let rows = reply["results"] as? [Object] else { throw Failure(status:502) }
                var clean = [Object]()
                for row in rows {
                    guard let id = row["serverId"] as? String, !id.isEmpty else { continue }
                    listed.insert(id)
                    clean.append(["serverId":id,"deviceName":row["deviceName"] as? String ?? "Xbox",
                                  "consoleType":row["consoleType"] as? String ?? ""])
                }
                return (status,["results":clean])
            }
            guard let id = body["serverId"] as? String, listed.contains(id) else { throw Failure(status:403) }
            let (status,reply) = try await fetch(origin+"/v5/sessions/home/play",body:body,bearer:ticket)
            guard let route = reply["sessionPath"] as? String,
                  route.range(of:#"\A/?v[0-9]+/sessions/home/[a-zA-Z0-9_-]{1,160}\z"#,options:.regularExpression) != nil
            else { throw Failure(status:502) }
            path = route.hasPrefix("/") ? route : "/" + route
            if closed || cancelledStart { await remove(); throw Failure(status:410) }
            return (status,[:])
        }
        if op == "stop" {
            if starting { cancelledStart = true }
            guard let current = path else { return (204,[:]) }
            let reply:Result
            do {
                reply = try await fetch(origin+current,method:"DELETE",bearer:ticket)
            } catch let error as Failure where error.status == 404 || error.status == 410 {
                reply = (204,[:])
            }
            if path == current { path = nil }
            return (reply.0,[:])
        }
        guard let current = path else { throw Failure(status:409) }
        let base = origin + current
        switch op {
        case "state","sdpResult","iceResult":
            let route = op == "state" ? "/state" : (op == "iceResult" ? "/ice" : "/sdp")
            let (status,record) = try await fetch(base+route,method:"GET",bearer:ticket)
            if status == 204 { return (204,[:]) }
            let key = op == "state" ? "state" : "exchangeResponse"
            guard let value = record[key] as? String else { throw Failure(status:502) }
            return (status,[key:value])
        case "connect":
            let grant = try await login.transfer()
            guard !closed, path == current else { throw Failure(status:410) }
            let reply = try await fetch(base+"/connect",body:["userToken":grant],bearer:ticket)
            return (reply.0,[:])
        case "sdp","ice","keepalive":
            let reply = try await fetch(base+"/"+op,body:op == "keepalive" ? nil : body,bearer:ticket)
            return (reply.0,[:])
        default: throw Failure(status:400)
        }
    }

    func call(_ op:String, _ body:Object) async -> Result {
        do { return try await run(op,body) }
        catch let failure as Failure { return (failure.status,[:]) }
        catch let error as URLError where error.code == .userAuthenticationRequired { return (403,[:]) }
        catch { return (502,[:]) }
    }

    private func remove() async {
        guard let current = path else { return }
        path = nil
        _ = try? await fetch(origin+current,method:"DELETE",bearer:ticket)
    }
    func close() {
        guard !closed else { return }
        closed = true
        Task {
            await remove()
            if !starting { client.finishTasksAndInvalidate() }
        }
    }
}
