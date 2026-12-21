import SwiftUI
import GameController

struct PadProfile: Codable {
    var keys = Array(0..<16)
    var dead = 9
    var chords = false
    var mapping: UInt64 {
        var bits: UInt64 = 0
        for (index, key) in keys.enumerated() { bits |= UInt64(key) << (4 * index) }
        return bits
    }
    func axis(_ value: Float) -> Int32 {
        let zone = Float(dead) / 100
        let scaled = max(0, (min(1, abs(value)) - zone) / (1 - zone))
        return Int32((value < 0 ? -scaled : scaled) * 32767)
    }
    static func load(_ game: String) -> PadProfile {
        guard let data = UserDefaults.standard.data(forKey:"pad." + game),
              let value = try? JSONDecoder().decode(PadProfile.self,from:data),
              value.keys.count == 16, value.keys.allSatisfy({ (0...15).contains($0) }),
              (0...35).contains(value.dead) else { return PadProfile() }
        return value
    }
}

struct PadSettings: View {
    let game: String
    @State private var profile = PadProfile()
    let names = ["× / A","○ / B","□ / X","△ / Y","←","→","↑","↓","L1","R1","L3","R3","Menu","Share","Pad","PS"]
    var body: some View {
        DisclosureGroup("Tay cầm · Đổi nút và vùng chết") {
            Text(GCController.controllers().first?.vendorName ?? "Chưa kết nối tay cầm")
            Toggle("Share + Menu → Pad · Share + L1 → PS",isOn:$profile.chords)
            Stepper("Vùng chết \(profile.dead)%",value:$profile.dead,in:0...35)
            ForEach(names.indices,id:\.self) { index in
                Picker(names[index],selection:$profile.keys[index]) {
                    ForEach(names.indices,id:\.self) { i in Text(names[i]).tag(i) }
                }
            }
            Button("Đặt lại") { profile = PadProfile() }
        }
        .onAppear { profile = PadProfile.load(game) }
        .onChange(of: game) { id in profile = PadProfile.load(id) }
        .onChange(of: profile.mapping) { _ in save() }
        .onChange(of: profile.dead) { _ in save() }
        .onChange(of: profile.chords) { _ in save() }
    }
    func save() {
        UserDefaults.standard.set(try? JSONEncoder().encode(profile),forKey:"pad." + game)
    }
}
