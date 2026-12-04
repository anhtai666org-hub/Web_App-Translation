package com.ninavtoker.swifttranslate

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.webkit.*
import android.view.Gravity
import android.widget.*
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONObject

class MainActivity : AppCompatActivity() {
    private val prefs by lazy { getSharedPreferences("swift_settings", MODE_PRIVATE) }
    private val captureCode=812
    private lateinit var web:WebView
    private val codes=listOf("vi","ja","en","zh")
    private val names=listOf("Tiếng Việt","Tiếng Nhật","Tiếng Anh","Tiếng Trung")
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private fun light()=when(prefs.getInt("theme",2)){1->true;0->(resources.configuration.uiMode and 0x30)==0x10;else->false}

    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);home()}
    private fun home(){
        web=WebView(this).apply{
            setBackgroundColor(if(light())0xFFF4F6FA.toInt() else 0xFF0B0E12.toInt())
            settings.javaScriptEnabled=true;settings.domStorageEnabled=true;settings.allowFileAccess=true
            webChromeClient=WebChromeClient()
            webViewClient=object:WebViewClient(){override fun onPageFinished(view:WebView?,url:String?){refreshState()}}
            addJavascriptInterface(Bridge(),"AndroidBridge")
            loadUrl("file:///android_asset/index.html")
        }
        setContentView(web)
    }
    inner class Bridge {
        @JavascriptInterface fun getState():String{
            val a=prefs.getInt("lang_from",0).coerceIn(0,3);val b=prefs.getInt("lang_to",1).coerceIn(0,3)
            return JSONObject().put("source",codes[a]).put("target",codes[b]).put("overlayOn",prefs.getBoolean("overlay_on",false)).put("theme",if(light())"light" else "dark").toString()
        }
        @JavascriptInterface fun saveLanguages(source:String,target:String){val a=codes.indexOf(source);val b=codes.indexOf(target);if(a>=0&&b>=0&&a!=b){prefs.edit().putInt("lang_from",a).putInt("lang_to",b).putString("overlay_pair","$source-$target").apply()}}
        @JavascriptInterface fun openSettings(){runOnUiThread{settingsPage()}}
        @JavascriptInterface fun toggleOverlay(){runOnUiThread{toggleOverlayNative()}}
        @JavascriptInterface fun saveKey(key:String){if(key.isNotBlank())SecureKeyStore.save(this@MainActivity,key)}
        @JavascriptInterface fun clearKey(){SecureKeyStore.clear(this@MainActivity)}
        @JavascriptInterface fun translate(text:String,source:String,target:String):String=try{
            val map=mapOf("vi" to "Vietnamese","ja" to "Japanese","en" to "English","zh" to "Chinese")
            val translated=TranslationClient.translate(SecureKeyStore.read(this@MainActivity),text,map[source]?:source,map[target]?:target)
            JSONObject().put("ok",true).put("translation",translated).toString()
        }catch(e:Exception){JSONObject().put("ok",false).put("error",e.message?:"Không thể dịch").toString()}
    }
    private fun toggleOverlayNative(){
        if(prefs.getBoolean("overlay_on",false)){
            stopService(Intent(this,OverlayService::class.java));prefs.edit().putBoolean("overlay_on",false).apply();refreshState();return
        }
        if(!Settings.canDrawOverlays(this)){startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")));Toast.makeText(this,"Hãy cấp quyền hiển thị trên ứng dụng khác rồi bật lại.",Toast.LENGTH_LONG).show();return}
        val pm=getSystemService(MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
        startActivityForResult(pm.createScreenCaptureIntent(),captureCode)
    }
    override fun onResume(){super.onResume();if(::web.isInitialized)refreshState()}
    private fun refreshState(){if(::web.isInitialized)web.post{web.evaluateJavascript("try{let s=JSON.parse(AndroidBridge.getState());screenOn=s.overlayOn;paintScreen();document.documentElement.dataset.theme=s.theme}catch(e){}",null)}}
    @Deprecated("MediaProjection consent")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){super.onActivityResult(requestCode,resultCode,data);if(requestCode==captureCode){
        if(resultCode==Activity.RESULT_OK&&data!=null){val i=Intent(this,OverlayService::class.java).putExtra("resultCode",resultCode).putExtra("captureData",data).putExtra("showBubble",prefs.getBoolean("bubble_enabled",true));ContextCompat.startForegroundService(this,i);prefs.edit().putBoolean("overlay_on",true).apply()}
        refreshState()
    }}

    private fun panelCard():LinearLayout=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(14),dp(16),dp(14));background=shape(if(light())Color.WHITE else 0xFF1B1B1F.toInt(),22,if(light())0xFFE1E4EA.toInt() else 0xFF303036.toInt())}
    private fun shape(color:Int,r:Int=18,stroke:Int=0)=GradientDrawable().apply{setColor(color);cornerRadius=dp(r).toFloat();if(stroke!=0)setStroke(dp(1),stroke)}
    private fun txt(s:String,size:Float=14f,color:Int=if(light())0xFF252A33.toInt() else Color.WHITE)=TextView(this).apply{text=s;textSize=size;setTextColor(color);setPadding(0,dp(4),0,dp(4))}
    private fun heading(s:String)=txt(s,12f,0xFF929AA6.toInt()).apply{setPadding(dp(4),dp(18),dp(4),dp(8))}
    private fun item(title:String,sub:String?=null,click:()->Unit):LinearLayout=LinearLayout(this).apply{
        orientation=LinearLayout.VERTICAL;isClickable=true;setPadding(dp(2),dp(9),dp(2),dp(9));setOnClickListener{click()}
        addView(txt(title,15f));if(sub!=null)addView(txt(sub,12f,0xFF929AA6.toInt()))
    }
    private fun segments(labels:List<String>,chosen:Int,callback:(Int)->Unit):LinearLayout=LinearLayout(this).apply{
        orientation=LinearLayout.HORIZONTAL
        labels.forEachIndexed{i,s->addView(TextView(this@MainActivity).apply{
            text=s;textSize=12f;gravity=Gravity.CENTER;setPadding(dp(3),dp(12),dp(3),dp(12))
            setTextColor(if(i==chosen)0xFFE8EEFF.toInt() else 0xFFB8BEC9.toInt())
            background=shape(if(i==chosen)0xFF25345D.toInt() else if(light())0xFFF0F2F6.toInt() else 0xFF25252A.toInt(),28,if(i==chosen)0xFF83A7FF.toInt() else 0)
            layoutParams=LinearLayout.LayoutParams(0,dp(42),1f).apply{if(i>0)leftMargin=dp(5)}
            setOnClickListener{callback(i)}
        })}
    }
    private fun settingsPage(){
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(10),dp(18),dp(30));setBackgroundColor(if(light())0xFFF4F5F8.toInt() else 0xFF101114.toInt())}
        val scroll=ScrollView(this).apply{isFillViewport=true;addView(root)}
        val top=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        top.addView(TextView(this).apply{text="‹";textSize=32f;gravity=Gravity.CENTER;setTextColor(if(light())Color.DKGRAY else Color.WHITE);background=shape(if(light())0xFFE9EBF0.toInt() else 0xFF24252B.toInt(),40);layoutParams=LinearLayout.LayoutParams(dp(48),dp(48));setOnClickListener{home()}})
        top.addView(txt("Cài đặt",20f).apply{gravity=Gravity.CENTER},LinearLayout.LayoutParams(0,-2,1f));top.addView(Space(this),LinearLayout.LayoutParams(dp(48),dp(48)));root.addView(top)

        root.addView(heading("BONG BÓNG NỔI"))
        val bubble=panelCard();val line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        val words=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;layoutParams=LinearLayout.LayoutParams(0,-2,1f)}
        words.addView(txt("Bong bóng nổi",15f));words.addView(txt("Kéo qua văn bản để dịch",12f,0xFF929AA6.toInt()))
        line.addView(words);line.addView(Switch(this).apply{isChecked=prefs.getBoolean("bubble_enabled",true);setOnCheckedChangeListener{_,v->prefs.edit().putBoolean("bubble_enabled",v).apply();sendBubbleSetting(v)}})
        bubble.addView(line);root.addView(bubble)

        root.addView(heading("GIAO DIỆN"));val ui=panelCard()
        ui.addView(txt("Vị trí bong bóng"));ui.addView(segments(listOf("Trái","Phải"),if(prefs.getString("side","right")=="left")0 else 1){val side=if(it==0)"left" else "right";prefs.edit().putString("side",side).apply();sendBubbleSide(side)})
        ui.addView(txt("Văn bản dịch",14f).apply{setPadding(0,dp(15),0,dp(5))});ui.addView(segments(listOf("Tiêu chuẩn","Đậm","Nhấn mạnh"),prefs.getInt("weight",0)){prefs.edit().putInt("weight",it).apply()})
        ui.addView(txt("Chủ đề lớp phủ",14f).apply{setPadding(0,dp(15),0,dp(5))});ui.addView(segments(listOf("Hệ thống","Sáng","Tối"),prefs.getInt("theme",2)){prefs.edit().putInt("theme",it).apply();settingsPage()})
        root.addView(ui)

        root.addView(heading("API KEY"));val keyCard=panelCard()
        keyCard.addView(txt("Gemini API Key",15f));keyCard.addView(txt("Khóa được mã hóa bằng Android Keystore. Lưu khóa mới sẽ thay thế khóa cũ.",12f,0xFF929AA6.toInt()))
        val key=EditText(this).apply{hint="Nhập API Key mới";setSingleLine(true);inputType=129;setTextColor(if(light())Color.BLACK else Color.WHITE);setHintTextColor(0xFF929AA6.toInt());background=shape(if(light())0xFFF2F4F7.toInt() else 0xFF111318.toInt(),12)}
        keyCard.addView(key,LinearLayout.LayoutParams(-1,dp(50)).apply{topMargin=dp(10)})
        keyCard.addView(item("Lưu API Key mới"){if(key.text.isNullOrBlank())Toast.makeText(this,"Nhập API Key trước nhé.",Toast.LENGTH_SHORT).show()else{SecureKeyStore.save(this,key.text.toString());key.text.clear();Toast.makeText(this,"Đã thay API Key cũ.",Toast.LENGTH_SHORT).show()}})
        keyCard.addView(item("Xóa API Key"){SecureKeyStore.clear(this);Toast.makeText(this,"Đã xóa API Key.",Toast.LENGTH_SHORT).show()});root.addView(keyCard)

        root.addView(heading("QUYỀN TRUY CẬP"));val perms=panelCard()
        perms.addView(item("Trợ năng","Cho phép thao tác văn bản khi ứng dụng hỗ trợ"){startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))})
        perms.addView(item("Hiển thị trên ứng dụng khác"){startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))});root.addView(perms)

        root.addView(heading("GIỚI THIỆU"));val about=panelCard()
        about.addView(item("Phiên bản","V26.12.4"){})
        about.addView(item("Ủng hộ Github của tác giả"){open("https://github.com/anhtai666org-hub/Web_App-Translation")})
        about.addView(item("Chính sách bảo mật"){document("Chính sách bảo mật",privacy)})
        about.addView(item("Giấy phép MIT"){document("Giấy phép MIT",mit)})
        about.addView(item("Giới thiệu"){document("Giới thiệu",aboutText)})
        about.addView(item("@ninavtokervietnam"){open("https://www.tiktok.com/@ninavtokervietnam")})
        about.addView(item("@nina_vtoker_nihon"){open("https://www.tiktok.com/@nina_vtoker_nihon")});root.addView(about)
        setContentView(scroll)
    }
    private fun sendBubbleSetting(v:Boolean){
        if(!prefs.getBoolean("overlay_on",false))return
        try{startService(Intent(this,OverlayService::class.java).setAction("swift.BUBBLE_VISIBILITY").putExtra("enabled",v))}catch(_:Exception){}
    }
    private fun sendBubbleSide(side:String){
        if(!prefs.getBoolean("overlay_on",false))return
        try{startService(Intent(this,OverlayService::class.java).setAction("swift.BUBBLE_SIDE").putExtra("side",side))}catch(_:Exception){}
    }
    private fun document(title:String,body:String){val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(14),dp(20),dp(30));setBackgroundColor(if(light())0xFFF4F5F8.toInt() else 0xFF101114.toInt())};root.addView(item("‹  Quay lại"){settingsPage()});root.addView(txt(title,23f));root.addView(txt(body,14f,if(light())0xFF343A45.toInt() else 0xFFD1D4DB.toInt()));setContentView(ScrollView(this).apply{addView(root)})}
    private fun open(url:String){startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}

    private val privacy="""CHÍNH SÁCH BẢO MẬT · SWIFT TRANSLATE

1. Phạm vi
Chính sách mô tả cách Swift Translate xử lý dữ liệu khi người dùng nhập văn bản, dùng dịch màn hình, cấp quyền Trợ năng hoặc gửi nội dung đến Google Gemini.

2. Dữ liệu được xử lý
Ứng dụng có thể xử lý văn bản người dùng nhập, văn bản OCR đọc từ màn hình trong phiên dịch, ngôn ngữ nguồn/đích, Gemini API Key do người dùng cung cấp và các tùy chọn giao diện. Ảnh màn hình chỉ được truy cập trong phiên MediaProjection sau khi Android hiển thị yêu cầu cấp phép và người dùng chấp thuận.

3. Mục đích
Dữ liệu được dùng để dịch, hiển thị kết quả, ghi nhớ cài đặt và vận hành tính năng người dùng chủ động bật. Ứng dụng không chủ đích dùng nội dung dịch để quảng cáo, lập hồ sơ hành vi hoặc bán dữ liệu.

4. Lưu trữ trên thiết bị
API Key được mã hóa bằng Android Keystore và lưu trong vùng dữ liệu riêng của ứng dụng. Khóa mới thay thế khóa cũ. Người dùng có thể xóa khóa trong Cài đặt. Văn bản OCR được xử lý trong bộ nhớ phục vụ dịch; phiên bản này không có kho lịch sử OCR dài hạn.

5. Chia sẻ với Google
Khi yêu cầu dịch, văn bản nguồn, ngôn ngữ nguồn/đích và API Key được gửi trực tiếp từ thiết bị đến Google Generative Language API. Đây là hoạt động cần thiết để tạo bản dịch. Việc Google lưu giữ hoặc xử lý tiếp tuân theo điều khoản và chính sách của Google. Không gửi mật khẩu, mã xác thực, dữ liệu tài chính hoặc thông tin nhạy cảm nếu bạn không muốn chuyển chúng đến nhà cung cấp bên ngoài.

6. Quyền Android
Quyền hiển thị trên ứng dụng khác dùng để vẽ bong bóng và thẻ dịch. MediaProjection dùng để đọc màn hình sau khi người dùng chấp thuận. Trợ năng có thể hỗ trợ đọc hoặc thay thế nội dung trong ô nhập liệu nhưng không phải ứng dụng nào cũng cho phép. Người dùng có thể thu hồi quyền trong cài đặt Android; tính năng liên quan sẽ ngừng hoạt động.

7. Bảo mật và lưu giữ
Cài đặt và API Key nằm trong vùng dữ liệu riêng của ứng dụng. Bản APK độc lập không dùng máy chủ Swift Translate để nhận văn bản dịch. Không có biện pháp bảo mật nào tuyệt đối; người dùng cần bảo vệ thiết bị và API Key.

8. Quyền người dùng
Người dùng có thể dừng dịch màn hình, tắt bong bóng, thu hồi quyền, xóa API Key hoặc gỡ ứng dụng. Gỡ ứng dụng xóa dữ liệu riêng theo cơ chế Android, trừ dữ liệu nằm trong bản sao lưu do hệ điều hành quản lý.

9. Người dùng nhỏ tuổi
Đây là công cụ dịch phổ thông. Người dùng nhỏ tuổi nên hỏi người giám hộ trước khi gửi dữ liệu cá nhân hoặc nội dung riêng tư đến dịch vụ AI bên ngoài.

10. Cập nhật
Chính sách có thể thay đổi theo phiên bản. Ngày hiệu lực: 04/12/2026.
Mã nguồn: https://github.com/anhtai666org-hub/Web_App-Translation

Đây là chính sách do dự án công bố, không phải chứng nhận kiểm toán độc lập."""
    private val aboutText="""SWIFT TRANSLATE · V26.12.4

Swift Translate là ứng dụng dịch thuật đa ngôn ngữ dành cho Android. Ứng dụng hỗ trợ dịch văn bản nhập thủ công và thử nghiệm nhận diện văn bản trên màn hình bằng OCR, sau đó gửi nội dung đến Google Gemini để dịch.

TÁC GIẢ VÀ MÃ NGUỒN
GitHub: https://github.com/anhtai666org-hub/Web_App-Translation

TIKTOK
@ninavtokervietnam
@nina_vtoker_nihon

MỤC TIÊU
• Giao diện gọn, dễ thao tác.
• Hỗ trợ tiếng Việt, Nhật, Anh và Trung.
• Người dùng tự quản lý Gemini API Key.
• Bong bóng nổi và công cụ quét văn bản trên màn hình.

GIỚI HẠN
OCR, thay thế văn bản và khả năng chạy nền phụ thuộc Android, quyền đã cấp và ứng dụng đang mở. Một số vùng bảo vệ, nội dung đồ họa hoặc ứng dụng chặn chụp màn hình có thể không đọc được. Bản dịch AI có thể sai; hãy kiểm tra trước khi sử dụng."""
    private val mit="""MIT License

Copyright (c) 2026 Swift Translate contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE."""
}
