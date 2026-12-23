import Foundation

enum OpenAIResponse {
    static func translation(_ reply:[String:Any]) throws -> String {
        let status = reply["status"] as? String ?? ""
        guard (status.isEmpty || status == "completed" || status == "incomplete"),
              let output = reply["output"] as? [[String:Any]]
        else { throw URLError(.cannotParseResponse) }
        var answer = ""
        for item in output {
            guard item["type"] as? String == "message", item["role"] as? String == "assistant",
                  let parts = item["content"] as? [[String:Any]] else { continue }
            for part in parts {
                guard part["type"] as? String == "output_text", let text = part["text"] as? String
                else { continue }
                answer += text
            }
        }
        answer = answer.trimmingCharacters(in:.whitespacesAndNewlines)
        guard (1...4096).contains(answer.count) else { throw URLError(.cannotParseResponse) }
        return answer
    }
}
