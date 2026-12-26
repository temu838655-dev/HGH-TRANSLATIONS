package vn.hgh;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.view.InputDevice;
import android.widget.*;

final class PadSettings {
    private static final String[] NAMES={"× / A","○ / B","□ / X","△ / Y","←","→","↑","↓","L1","R1","L3","R3","Menu","Share","Pad","PS"};
    final long mapping;
    final boolean chords;
    final int dead;
    private final SharedPreferences prefs;

    PadSettings(Play owner) {
        this(owner, owner.gameId());
    }
    PadSettings(android.content.Context context, String gameId) {
        String id = (gameId != null && gameId.matches("[a-zA-Z0-9_-]{1,64}")) ? gameId : "default";
        prefs = context.getSharedPreferences("pad." + id, 0);
        mapping = prefs.getLong("mapping", 0xfedcba9876543210L);
        chords = prefs.getBoolean("chords", false);
        dead = prefs.getInt("dead", 9);
    }
    static String devices() {
        StringBuilder list=new StringBuilder();
        for(int id: InputDevice.getDeviceIds()){
            InputDevice d=InputDevice.getDevice(id);
            if(d==null||d.isVirtual()||!d.supportsSource(InputDevice.SOURCE_GAMEPAD))continue;
            String family;
            switch(d.getVendorId()){
                case 0x054c:family="Sony";break;
                case 0x045e:family="Xbox";break;
                case 0x057e:family="Nintendo";break;
                default:family="Gamepad";
            }
            list.append(family).append(" · ").append(d.getName()).append("\n");
        }
        return list.length()==0?"Chưa kết nối tay cầm":list.toString();
    }
    void edit(Play owner) {
        edit(owner, owner.gameId());
    }
    void edit(android.content.Context owner, String gameId) {
        ScrollView scroll=new ScrollView(owner);
        LinearLayout rows=new LinearLayout(owner);
        rows.setOrientation(LinearLayout.VERTICAL);
        int unit=Math.round(4*owner.getResources().getDisplayMetrics().density);
        rows.setPadding(unit*5,unit*3,unit*5,unit*3);
        rows.setBackgroundColor(0xff282627);
        scroll.addView(rows);
        TextView info=new TextView(owner);info.setText(devices());info.setTextSize(16);info.setTextColor(0xffffd598);rows.addView(info);
        CheckBox combo=new CheckBox(owner);
        combo.setText("Share + Menu → Pad · Share + L1 → PS");
        combo.setChecked(chords);rows.addView(combo);
        NumberPicker zone=new NumberPicker(owner);
        zone.setMaxValue(35);zone.setValue(dead);
        zone.setFormatter(n->"Vùng chết "+n+" %");rows.addView(zone);
        Spinner[] picks=new Spinner[16];
        for(int i=0;i<16;i++){
            LinearLayout row=new LinearLayout(owner);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(unit*12);
            TextView from=new TextView(owner);from.setTextSize(16);from.setTextColor(0xfff3eee9);from.setText(NAMES[i]+"  →  ");
            row.addView(from,new LinearLayout.LayoutParams(0,-2,1));
            Spinner pick=picks[i]=new Spinner(owner);
            pick.setAdapter(new ArrayAdapter<>(owner,android.R.layout.simple_spinner_dropdown_item,NAMES));
            pick.setSelection((int)(mapping>>>(4*i))&15);
            row.addView(pick,new LinearLayout.LayoutParams(0,unit*12,1));rows.addView(row);
        }
        String label = (gameId == null || gameId.isEmpty()) ? "default" : gameId;
        new AlertDialog.Builder(owner, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Gán phím · "+label).setView(scroll)
            .setPositiveButton("Lưu",(d,w)->{
                long bits=0;
                for(int i=0;i<16;i++)bits|=(long)picks[i].getSelectedItemPosition()<<(4*i);
                prefs.edit().putLong("mapping",bits).putInt("dead",zone.getValue()).putBoolean("chords",combo.isChecked()).apply();
            }).setNeutralButton("Đặt lại",(d,w)->prefs.edit().clear().apply()).setNegativeButton("Hủy",null).show();
    }
}
