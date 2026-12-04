package com.ninavtoker.swifttranslate

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private val prefs by lazy { getSharedPreferences("swift_settings", MODE_PRIVATE) }
    private lateinit var page: LinearLayout
    private val captureCode = 812

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); home() }

    private fun column(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(22,18,22,28); setBackgroundColor(0xFF101114.toInt())
    }
    private fun label(value: String, size: Float = 15f, color: Int = 0xFFF3F4F7.toInt()) =
        TextView(this).apply { text=value; textSize=size; setTextColor(color); setPadding(0,9,0,9) }
    private fun action(value: String, onClick: () -> Unit) = Button(this).apply {
        text=value; isAllCaps=false; setOnClickListener { onClick() }
    }
    private fun show(view: View) { setContentView(ScrollView(this).apply { addView(view) }) }

    private fun home() {
        page=column()
        page.addView(label("Swift Translate",27f))
        page.addView(label("DỊCH MÀN HÌNH",12f,0xFF9BA3B2.toInt()))
        page.addView(label(if(prefs.getBoolean("overlay_on",false)) "● Đang bật" else "● Đã tắt",19f,0xFF70DDB5.toInt()))
        page.addView(action(if(prefs.getBoolean("overlay_on",false)) "⏻  TẮT DỊCH MÀN HÌNH" else "⏻  BẬT DỊCH MÀN HÌNH"){ toggleOverlay() })
        page.addView(label("Giữ bong bóng 1 giây rồi rê kính lúp trên văn bản. Bản dịch sẽ cập nhật ngay khi quét.",13f,0xFFADB3BE.toInt()))
        page.addView(action("Dịch văn bản"){ textTranslator() })
        page.addView(action("Cài đặt  ⚙"){ settings() })
        page.addView(label("V26.12.4",12f,0xFF777D88.toInt()))
        show(page)
    }

    private fun toggleOverlay() {
        if(prefs.getBoolean("overlay_on",false)) {
            stopService(Intent(this,OverlayService::class.java))
            prefs.edit().putBoolean("overlay_on",false).apply(); home(); return
        }
        if(!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))
            Toast.makeText(this,"Cấp quyền hiển thị trên ứng dụng khác, rồi bật lại.",Toast.LENGTH_LONG).show(); return
        }
        val manager=getSystemService(MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(),captureCode)
    }

    @Deprecated("MediaProjection consent result")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==captureCode && resultCode==Activity.RESULT_OK && data!=null) {
            val service=Intent(this,OverlayService::class.java).putExtra("resultCode",resultCode).putExtra("captureData",data)
            ContextCompat.startForegroundService(this,service)
            prefs.edit().putBoolean("overlay_on",true).apply(); home()
        }
    }

    private fun settings() {
        page=column()
        page.addView(action("←  Quay lại"){home()})
        page.addView(label("Cài đặt",26f))
        page.addView(label("BONG BÓNG NỔI",12f,0xFF9BA3B2.toInt()))
        page.addView(action(if(prefs.getBoolean("overlay_on",false)) "Đang bật · Chạm để tắt" else "Đang tắt · Chạm để bật"){toggleOverlay()})
        page.addView(label("Vị trí bong bóng"))
        val sides=RadioGroup(this).apply{orientation=RadioGroup.HORIZONTAL}
        val left=RadioButton(this).apply{text="Trái";id=View.generateViewId()}
        val right=RadioButton(this).apply{text="Phải";id=View.generateViewId()}
        sides.addView(left);sides.addView(right);sides.check(if(prefs.getString("side","right")=="left")left.id else right.id)
        sides.setOnCheckedChangeListener{_,id->prefs.edit().putString("side",if(id==left.id)"left" else "right").apply()}
        page.addView(sides)
        page.addView(label("VĂN BẢN DỊCH",12f,0xFF9BA3B2.toInt()))
        val weights=RadioGroup(this).apply{orientation=RadioGroup.HORIZONTAL}
        listOf("Tiêu chuẩn","Đậm","Nhấn mạnh").forEachIndexed{i,s->val b=RadioButton(this).apply{text=s;id=View.generateViewId()};weights.addView(b);if(prefs.getInt("weight",0)==i)weights.check(b.id);b.setOnClickListener{prefs.edit().putInt("weight",i).apply()}}
        page.addView(weights)
        page.addView(label("CHỦ ĐỀ LỚP PHỦ",12f,0xFF9BA3B2.toInt()))
        val themes=RadioGroup(this).apply{orientation=RadioGroup.HORIZONTAL}
        listOf("Hệ thống","Sáng","Tối").forEachIndexed{i,s->val b=RadioButton(this).apply{text=s;id=View.generateViewId()};themes.addView(b);if(prefs.getInt("theme",2)==i)themes.check(b.id);b.setOnClickListener{prefs.edit().putInt("theme",i).apply()}}
        page.addView(themes)
        page.addView(label("GEMINI API KEY",12f,0xFF9BA3B2.toInt()))
        page.addView(label("API Key được mã hóa bằng Android Keystore. Lưu Key mới sẽ thay thế Key cũ.",13f,0xFFADB3BE.toInt()))
        val key=EditText(this).apply{hint="Nhập Gemini API Key";setSingleLine(true);inputType=129;setTextColor(-1);setHintTextColor(0xFF858B96.toInt())}
        page.addView(key)
        page.addView(action("Lưu API Key mới"){if(key.text.isNullOrBlank())Toast.makeText(this,"Hãy nhập API Key.",Toast.LENGTH_SHORT).show()else{SecureKeyStore.save(this,key.text.toString());key.text.clear();Toast.makeText(this,"Đã thay API Key cũ.",Toast.LENGTH_SHORT).show()}})
        page.addView(action("Xóa API Key"){SecureKeyStore.clear(this);Toast.makeText(this,"Đã xóa API Key.",Toast.LENGTH_SHORT).show()})
        page.addView(label("QUYỀN TRUY CẬP",12f,0xFF9BA3B2.toInt()))
        page.addView(action("Mở cài đặt Trợ năng"){startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))})
        page.addView(action("Quản lý quyền Overlay"){startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))})
        page.addView(label("GIỚI THIỆU",12f,0xFF9BA3B2.toInt()))
        page.addView(label("Phiên bản                                      V26.12.4",14f))
        page.addView(action("Ủng hộ Github của tác giả"){open("https://github.com/anhtai666org-hub/Web_App-Translation")})
        page.addView(action("Chính sách bảo mật"){document("Chính sách bảo mật",privacy)})
        page.addView(action("Điều khoản dịch vụ"){document("Điều khoản dịch vụ",terms)})
        page.addView(action("Giấy phép MIT"){open("https://opensource.org/license/mit")})
        page.addView(action("@ninavtokervietnam"){open("https://www.tiktok.com/@ninavtokervietnam")})
        page.addView(action("@nina_vtoker_nihon"){open("https://www.tiktok.com/@nina_vtoker_nihon")})
        show(page)
    }

    private fun textTranslator() {
        val box=EditText(this).apply{hint="Nhập văn bản cần dịch";minLines=4;gravity=android.view.Gravity.TOP;setTextColor(-1)}
        val langs=listOf("Tiếng Việt","Tiếng Nhật","Tiếng Anh","Tiếng Trung")
        val from=Spinner(this).apply{adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,langs)}
        val to=Spinner(this).apply{adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,langs);setSelection(1)}
        val output=label("",17f)
        val layout=column();layout.addView(action("←  Quay lại"){home()});layout.addView(label("Dịch văn bản",24f));layout.addView(from);layout.addView(to);layout.addView(box)
        layout.addView(action("Dịch"){val input=box.text.toString();if(input.isNotBlank()){output.text="Đang dịch…";Thread{try{val result=TranslationClient.translate(SecureKeyStore.read(this),input,langs[from.selectedItemPosition],langs[to.selectedItemPosition]);runOnUiThread{output.text=result}}catch(e:Exception){runOnUiThread{output.text=e.message}}}.start()}})
        layout.addView(output);show(layout)
    }

    private fun document(title:String,body:String){val p=column();p.addView(action("←  Quay lại"){settings()});p.addView(label(title,24f));p.addView(label(body,14f,0xFFD1D4DB.toInt()));show(p)}
    private fun open(url:String){startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}

    private val privacy="""CHÍNH SÁCH BẢO MẬT · SWIFT TRANSLATE

1. Phạm vi và nguyên tắc
Swift Translate hỗ trợ dịch văn bản do người dùng chủ động nhập hoặc chọn trên màn hình. Ứng dụng không yêu cầu tài khoản và không có máy chủ lưu trữ nội dung dịch do tác giả vận hành.

2. API Key
Người dùng tự cung cấp Gemini API Key. Key được mã hóa AES-GCM bằng khóa lưu trong Android Keystore; dữ liệu mã hóa được giữ trong vùng lưu trữ riêng của ứng dụng. Khi lưu Key mới, giá trị đã mã hóa trước đó được thay thế. Người dùng có thể xóa Key trong Cài đặt. API Key vẫn được gửi đến Google để xác thực yêu cầu dịch; không chia sẻ Key công khai.

3. Văn bản và hình ảnh màn hình
Khi dùng dịch văn bản, nội dung nhập được gửi qua HTTPS đến Google Gemini API. Khi dùng dịch màn hình, hình ảnh màn hình được thu nhận qua phiên MediaProjection do Android yêu cầu người dùng xác nhận. Ứng dụng xử lý hình ảnh trên thiết bị để nhận diện chữ; phần văn bản nhận diện được mới được gửi đi dịch. Nội dung người dùng chọn có thể chứa dữ liệu cá nhân. Không chọn mật khẩu, mã xác thực, dữ liệu tài chính hoặc thông tin nhạy cảm.

4. Quyền Android
Quyền hiển thị trên ứng dụng khác cho phép vẽ bong bóng và khung dịch. MediaProjection cho phép đọc nội dung hình ảnh màn hình trong phiên được người dùng chấp thuận. Quyền Trợ năng chỉ được dùng cho thao tác văn bản mà người dùng chủ động yêu cầu trong phiên bản có hỗ trợ. Người dùng có thể thu hồi các quyền này trong Cài đặt Android.

5. Bên thứ ba
Nội dung gửi đến Gemini chịu sự điều chỉnh bởi điều khoản và chính sách dữ liệu của Google. Ứng dụng không kiểm soát cách nhà cung cấp bên thứ ba xử lý dữ liệu sau khi nhận yêu cầu.

6. Lưu trữ và xóa
API Key và tùy chọn ứng dụng được lưu cục bộ. Người dùng có thể xóa Key, tắt dịch màn hình, dừng chia sẻ màn hình, thu hồi quyền hoặc gỡ ứng dụng. Việc gỡ ứng dụng xóa dữ liệu riêng theo cơ chế Android, nhưng không xóa dữ liệu đã được gửi cho nhà cung cấp dịch vụ.

7. Trẻ vị thành niên và chi phí
Người chưa đủ tuổi cần có sự hướng dẫn của cha mẹ hoặc người giám hộ khi tạo API Key và sử dụng dịch vụ có thể phát sinh chi phí. Người dùng chịu trách nhiệm kiểm tra hạn mức và điều kiện tài khoản Google của mình.

8. Thay đổi chính sách
Chính sách có thể được cập nhật khi ứng dụng thay đổi chức năng hoặc cách xử lý dữ liệu. Mã nguồn và thông tin phiên bản được công bố tại GitHub:
https://github.com/anhtai666org-hub/Web_App-Translation
"""
    private val terms="""ĐIỀU KHOẢN DỊCH VỤ · SWIFT TRANSLATE

1. Phạm vi
Swift Translate là công cụ hỗ trợ dịch tự động, không thay thế dịch thuật chuyên nghiệp hoặc tư vấn pháp lý, y tế, tài chính.

2. Sử dụng hợp pháp
Người dùng chỉ được chọn và xử lý nội dung mà mình có quyền truy cập. Không sử dụng ứng dụng để xâm phạm quyền riêng tư, bí mật hoặc quyền của người khác.

3. Dịch vụ bên thứ ba
Dịch AI phụ thuộc Google Gemini API, kết nối Internet, API Key và hạn mức của nhà cung cấp. Giá, tính khả dụng và chính sách của Google có thể thay đổi độc lập với ứng dụng.

4. Giới hạn kỹ thuật
OCR có thể nhận diện sai. Một số ứng dụng chặn chụp màn hình, dùng giao diện tùy biến hoặc không cung cấp văn bản cho hệ thống trợ năng. Vì vậy không bảo đảm nhận diện hay dịch được mọi nội dung trên mọi ứng dụng.

5. API Key và phí
Người dùng tự quản lý API Key, hạn mức, bảo mật và chi phí phát sinh từ Key. Tác giả không chịu trách nhiệm cho việc Key bị người dùng tự chia sẻ hoặc lạm dụng.

6. Kết quả dịch
Bản dịch có thể sai, thiếu ngữ cảnh hoặc không phù hợp. Người dùng cần tự kiểm tra trước khi dùng trong tình huống quan trọng.

7. Giấy phép và tài sản
Mã nguồn được cấp phép theo MIT trong phạm vi tệp LICENSE. Nhãn hiệu và tài sản của bên thứ ba thuộc chủ sở hữu tương ứng.

8. Miễn trừ
Ứng dụng được cung cấp theo hiện trạng, không có bảo đảm về độ chính xác, tính liên tục hoặc tương thích tuyệt đối. Trong phạm vi pháp luật cho phép, tác giả không chịu trách nhiệm cho thiệt hại phát sinh từ việc sử dụng bản dịch hoặc dịch vụ bên thứ ba.

9. Cập nhật
Điều khoản có thể được sửa đổi theo phiên bản. Mã nguồn:
https://github.com/anhtai666org-hub/Web_App-Translation
"""
}
