package com.ninavtoker.swifttranslate

import android.app.*
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.*
import android.widget.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)
    private val prefs by lazy { getSharedPreferences("swift_settings", MODE_PRIVATE) }
    private var projection: MediaProjection? = null
    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() { main.post { stopSelf() } }
    }
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var bubble: TextView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var lens: LensView? = null
    private var lensParams: WindowManager.LayoutParams? = null
    private var resultCard: LinearLayout? = null
    private var resultParams: WindowManager.LayoutParams? = null
    private var sourceLabel: TextView? = null
    private var translatedLabel: TextView? = null
    private var panel: View? = null
    private var languagePanel: View? = null
    private var bubbleVisible = true
    private var lastLensX = 0
    private var lastLensY = 0
    private var downRawX = 0f
    private var downRawY = 0f
    private var downAt = 0L
    private var startX = 0
    private var startY = 0
    private var moved = false
    private var movingBubble = false
    private var lastOcr = ""
    private var lastScanAt = 0L
    private var lastInteraction = SystemClock.elapsedRealtime()
    private var collapsed = false
    private val d get() = resources.displayMetrics.density
    private fun lightTheme(): Boolean = when(prefs.getInt("theme",2)) { 1 -> true; 0 -> (resources.configuration.uiMode and 0x30) == 0x10; else -> false }
    private val recognizers: List<TextRecognizer> by lazy {
        listOf(
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS),
            TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build()),
            TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        )
    }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        bubbleVisible = prefs.getBoolean("bubble_enabled", true)
        main.postDelayed(collapseTask, 1000)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "swift.BUBBLE_VISIBILITY") {
            bubbleVisible = intent.getBooleanExtra("enabled", true)
            if (bubbleVisible && projection != null && bubble == null) createBubble()
            if (!bubbleVisible) removeBubble()
            return START_NOT_STICKY
        }
        if (intent?.action == "swift.BUBBLE_SIDE") {
            val side=intent.getStringExtra("side") ?: "right"
            prefs.edit().putString("side",side).apply()
            bubbleParams?.let { p ->
                p.x=if(side=="left") (if(collapsed)0 else 8*d.toInt()) else resources.displayMetrics.widthPixels-p.width-(if(collapsed)0 else 8*d.toInt())
                bubble?.let { try { wm.updateViewLayout(it,p) } catch (_:Exception) {} }
            }
            return START_NOT_STICKY
        }
        val resultCode = intent?.getIntExtra("resultCode", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra("captureData", Intent::class.java)
            else @Suppress("DEPRECATION") intent?.getParcelableExtra("captureData")
        if (data != null && projection == null) {
            startCapture(resultCode, data)
            bubbleVisible = intent?.getBooleanExtra("showBubble", prefs.getBoolean("bubble_enabled", true)) ?: prefs.getBoolean("bubble_enabled", true)
            if (bubbleVisible && bubble == null) createBubble()
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val channel = "swift_translate_running"
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(channel, "Swift Translate", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(this, channel).setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("Swift Translate đang hoạt động")
            .setContentText("Dịch màn hình được bật theo yêu cầu của bạn")
            .setOngoing(true).build()
    }

    private fun startCapture(code: Int, data: Intent) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(41, notification(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else startForeground(41, notification())
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(code, data)
            projection?.registerCallback(projectionCallback, main)
            val metrics = resources.displayMetrics
            reader = ImageReader.newInstance(metrics.widthPixels, metrics.heightPixels, PixelFormat.RGBA_8888, 3)
            display = projection?.createVirtualDisplay(
                "SwiftTranslateScreen", metrics.widthPixels, metrics.heightPixels, metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader?.surface, null, main
            )
        } catch (e: Exception) {
            Toast.makeText(this, "Không thể khởi động chụp màn hình: " + (e.message ?: ""), Toast.LENGTH_LONG).show()
            stopSelf()
        }
    }

    private fun createBubble() {
        if (bubble != null || !bubbleVisible) return
        val view = TextView(this).apply {
            text = "文A"; textSize = 17f; gravity = Gravity.CENTER
            setTextColor(0xFF2856D8.toInt())
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE); setStroke((3*d).toInt(), 0xFF344D75.toInt()) }
            elevation = 12*d
        }
        bubble = view
        val width = resources.displayMetrics.widthPixels
        val p = WindowManager.LayoutParams((48*d).toInt(), (48*d).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (prefs.getString("side","right") == "left") (6*d).toInt() else width - (54*d).toInt()
            y = resources.displayMetrics.heightPixels / 2
        }
        bubbleParams = p
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    touchActivity()
                    downAt = SystemClock.elapsedRealtime()
                    downRawX = event.rawX; downRawY = event.rawY; startX = p.x; startY = p.y
                    moved = false; movingBubble = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!moved && abs(dx) + abs(dy) > 12*d) {
                        moved = true
                        if (SystemClock.elapsedRealtime() - downAt >= 1000) movingBubble = true
                        else showLens(downRawX, downRawY)
                    }
                    if (moved && movingBubble) {
                        p.x = (startX + dx).toInt().coerceIn(0, resources.displayMetrics.widthPixels - p.width)
                        p.y = (startY + dy).toInt().coerceIn(30, resources.displayMetrics.heightPixels - p.height)
                        wm.updateViewLayout(view,p)
                    } else if (moved) moveLens(event.rawX,event.rawY)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (movingBubble) snapBubbleToEdge()
                    else if (moved) hideLens()
                    else showControlPanel()
                    touchActivity()
                    true
                }
                else -> true
            }
        }
        wm.addView(view,p)
    }

    private fun touchActivity() {
        lastInteraction = SystemClock.elapsedRealtime()
        if (collapsed) expandBubble()
    }

    private val collapseTask = object : Runnable {
        override fun run() {
            if (!collapsed && SystemClock.elapsedRealtime() - lastInteraction >= 3000 && lens == null && panel == null) collapseBubble()
            main.postDelayed(this,1000)
        }
    }

    private fun collapseBubble() {
        val view = bubble ?: return
        val p = bubbleParams ?: return
        collapsed = true
        p.width = (8*d).toInt(); p.height = (46*d).toInt()
        p.x = if (p.x < resources.displayMetrics.widthPixels/2) 0 else resources.displayMetrics.widthPixels-p.width
        view.text = ""
        view.background = GradientDrawable().apply { cornerRadius = 8*d; setColor(0xCCB8C0CE.toInt()) }
        wm.updateViewLayout(view,p)
    }

    private fun expandBubble() {
        val view = bubble ?: return
        val p = bubbleParams ?: return
        collapsed = false
        p.width = (48*d).toInt(); p.height = (48*d).toInt()
        p.x = if (p.x < resources.displayMetrics.widthPixels/2) (8*d).toInt() else resources.displayMetrics.widthPixels-p.width-(8*d).toInt()
        view.text = "文A"
        view.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE); setStroke((3*d).toInt(),0xFF344D75.toInt()) }
        wm.updateViewLayout(view,p)
    }

    private fun removeBubble() {
        bubble?.let { try { wm.removeView(it) } catch (_:Exception) {} }
        bubble = null; bubbleParams = null; collapsed = false
    }

    private fun snapBubbleToEdge() {
        val p = bubbleParams ?: return
        val left = p.x + p.width/2 < resources.displayMetrics.widthPixels/2
        p.x = if (left) (8*d).toInt() else resources.displayMetrics.widthPixels-p.width-(8*d).toInt()
        prefs.edit().putString("side",if(left)"left" else "right").apply()
        bubble?.let { wm.updateViewLayout(it,p) }
    }

    private fun showControlPanel() {
        if (panel != null) { removePanel(); return }
        val root = FrameLayout(this).apply {
            setBackgroundColor(0x77000000)
            setOnClickListener { removePanel() }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((14*d).toInt(),(12*d).toInt(),(14*d).toInt(),(12*d).toInt())
            background = GradientDrawable().apply { setColor(if(lightTheme())0xF7FFFFFF.toInt() else 0xF21A1B20.toInt()); cornerRadius = 25*d; setStroke((1*d).toInt(),if(lightTheme())0xFFD7DDE7.toInt() else 0xFF59667C.toInt()) }
            isClickable = true
        }
        fun control(label:String, color:Int, callback:()->Unit) = TextView(this).apply {
            text=label; textSize=17f; gravity=Gravity.CENTER; setTextColor(if(lightTheme())0xFF202631.toInt() else Color.WHITE)
            background=GradientDrawable().apply{cornerRadius=18*d;setColor(color)}
            setPadding((12*d).toInt(),(12*d).toInt(),(12*d).toInt(),(12*d).toInt())
            setOnClickListener{callback()}
        }
        val langs=listOf("Tiếng Việt","Tiếng Nhật","Tiếng Anh","Tiếng Trung")
        val from=prefs.getInt("lang_from",0); val to=prefs.getInt("lang_to",1)
        box.addView(control("${langs[from]}     ⇄     ${langs[to]}",0xFF242C3A.toInt()){showLanguagePicker()})
        val actions=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER;setPadding(0,(10*d).toInt(),0,0)}
        actions.addView(control("⏻",0xFF713344.toInt()){prefs.edit().putBoolean("overlay_on",false).apply();removePanel();stopSelf()},LinearLayout.LayoutParams(0,(48*d).toInt(),1f))
        actions.addView(control("⌂",0xFF343943.toInt()){removePanel();startActivity(Intent(this@OverlayService,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))},LinearLayout.LayoutParams(0,(48*d).toInt(),1f).apply{leftMargin=(8*d).toInt()})
        actions.addView(control("×",0xFF344B82.toInt()){removePanel()},LinearLayout.LayoutParams(0,(48*d).toInt(),1f).apply{leftMargin=(8*d).toInt()})
        box.addView(actions)
        root.addView(box,FrameLayout.LayoutParams((min(330*d,resources.displayMetrics.widthPixels-28*d)).toInt(),WindowManager.LayoutParams.WRAP_CONTENT,Gravity.CENTER))
        val p=WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT)
        panel=root;wm.addView(root,p)
    }

    private fun showLanguagePicker() {
        removePanel()
        if(languagePanel!=null){removeLanguagePanel();return}
        val root=FrameLayout(this).apply{setBackgroundColor(0x88000000.toInt());setOnClickListener{removeLanguagePanel()}}
        val box=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL;setPadding((18*d).toInt(),(16*d).toInt(),(18*d).toInt(),(16*d).toInt())
            background=GradientDrawable().apply{setColor(if(lightTheme())Color.WHITE else 0xFF1A2029.toInt());cornerRadius=24*d;setStroke((1*d).toInt(),if(lightTheme())0xFFD7DDE7.toInt() else 0xFF53617A.toInt())};isClickable=true
        }
        val langs=listOf("Tiếng Việt","Tiếng Nhật","Tiếng Anh","Tiếng Trung")
        val codes=listOf("vi","ja","en","zh")
        fun title(t:String)=TextView(this).apply{text=t;textSize=13f;setTextColor(if(lightTheme())0xFF727C8A.toInt() else 0xFF9EAABD.toInt());setPadding(0,(8*d).toInt(),0,(5*d).toInt())}
        fun options(source:Boolean){
            val current=prefs.getInt(if(source)"lang_from" else "lang_to",if(source)0 else 1)
            box.addView(title(if(source)"DỊCH TỪ" else "DỊCH SANG"))
            val grid=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
            langs.forEachIndexed{i,name->
                val other=prefs.getInt(if(source)"lang_to" else "lang_from",if(source)0 else 1)
                val b=TextView(this).apply{
                    text=name;gravity=Gravity.CENTER;textSize=11f;setTextColor(if(lightTheme())0xFF202631.toInt() else Color.WHITE)
                    background=GradientDrawable().apply{cornerRadius=12*d;setColor(if(i==current)0xFF304D91.toInt() else 0xFF2A303A.toInt());if(i==other)setStroke((1*d).toInt(),0xFF4A4F59.toInt())}
                    alpha=if(i==other).4f else 1f
                    layoutParams=LinearLayout.LayoutParams(0,(44*d).toInt(),1f).apply{if(i>0)leftMargin=(4*d).toInt()}
                    setOnClickListener{
                        if(i==other)return@setOnClickListener
                        prefs.edit().putInt(if(source)"lang_from" else "lang_to",i).apply()
                        prefs.edit().putString("overlay_pair","${codes[prefs.getInt("lang_from",0)]}-${codes[prefs.getInt("lang_to",1)]}").apply()
                        removeLanguagePanel();showControlPanel()
                    }
                };grid.addView(b)
            };box.addView(grid)
        }
        box.addView(TextView(this).apply{text="Chọn ngôn ngữ";textSize=18f;setTextColor(if(lightTheme())0xFF202631.toInt() else Color.WHITE)})
        options(true);options(false)
        box.addView(TextView(this).apply{text="Đóng";gravity=Gravity.CENTER;textSize=14f;setTextColor(0xFF9DB8FF.toInt());setPadding(0,(14*d).toInt(),0,0);setOnClickListener{removeLanguagePanel()}})
        root.addView(box,FrameLayout.LayoutParams((min(350*d,resources.displayMetrics.widthPixels-28*d)).toInt(),WindowManager.LayoutParams.WRAP_CONTENT,Gravity.CENTER))
        val lp=WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT)
        languagePanel=root;wm.addView(root,lp)
    }
    private fun removePanel() {
        panel?.let { try { wm.removeView(it) } catch (_:Exception) {} }
        panel=null
    }
    private fun removeLanguagePanel() {
        languagePanel?.let { try { wm.removeView(it) } catch (_:Exception) {} }
        languagePanel=null
    }

    private fun showLens(x:Float,y:Float) {
        if (reader==null) { Toast.makeText(this,"Chưa có phiên chụp màn hình.",Toast.LENGTH_SHORT).show(); return }
        if (lens!=null) return
        lens=LensView(this)
        lensParams=WindowManager.LayoutParams((40*d).toInt(),(40*d).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply { gravity=Gravity.TOP or Gravity.START }
        wm.addView(lens,lensParams)
        moveLens(x,y)
    }

    private fun moveLens(x:Float,y:Float) {
        lensParams?.let { p ->
            p.x=(x-20*d).toInt().coerceIn(0,resources.displayMetrics.widthPixels-p.width)
            p.y=(y-20*d).toInt().coerceIn(0,resources.displayMetrics.heightPixels-p.height)
            lens?.let { try { wm.updateViewLayout(it,p) } catch (_:Exception) {} }
        }
        lastLensX=x.toInt(); lastLensY=y.toInt()
        scanAt(x.toInt(),y.toInt())
    }

    private fun scanAt(x:Int,y:Int) {
        val now=SystemClock.elapsedRealtime()
        if(now-lastScanAt<350 || !busy.compareAndSet(false,true)) return
        lastScanAt=now
        val frame=try { reader?.acquireLatestImage() } catch (_:Exception) { null }
        if(frame==null){busy.set(false);return}
        worker.execute {
            try {
                val full=imageBitmap(frame)
                val sx=full.width.toFloat()/resources.displayMetrics.widthPixels
                val sy=full.height.toFloat()/resources.displayMetrics.heightPixels
                val px=(x*sx).toInt().coerceIn(0,full.width-1)
                val py=(y*sy).toInt().coerceIn(0,full.height-1)
                val rx=(280*d*sx).toInt(); val ry=(160*d*sy).toInt()
                val rect=Rect(max(0,px-rx),max(0,py-ry),min(full.width,px+rx),min(full.height,py+ry))
                val crop=Bitmap.createBitmap(full,rect.left,rect.top,rect.width(),rect.height())
                full.recycle()
                recognize(crop)
            } catch (_:Exception) { busy.set(false) }
            finally { frame.close() }
        }
    }

    private fun imageBitmap(image:Image):Bitmap {
        val plane=image.planes[0]; val pixel=plane.pixelStride; val row=plane.rowStride
        val padded=Bitmap.createBitmap(image.width+(row-pixel*image.width)/pixel,image.height,Bitmap.Config.ARGB_8888)
        padded.copyPixelsFromBuffer(plane.buffer)
        val bitmap=Bitmap.createBitmap(padded,0,0,image.width,image.height)
        padded.recycle()
        return bitmap
    }

    private fun recognize(bitmap:Bitmap) {
        val input=InputImage.fromBitmap(bitmap,0)
        val tasks=recognizers.map { it.process(input) }
        Tasks.whenAllComplete(tasks).addOnCompleteListener {
            val candidates=tasks.mapNotNull { try { it.result?.text } catch (_:Exception) { null } }
            val detected=candidates.maxByOrNull { it.length }.orEmpty().trim()
            bitmap.recycle()
            if(detected.isBlank() || detected==lastOcr){busy.set(false);return@addOnCompleteListener}
            lastOcr=detected
            translateLive(detected,lastLensX,lastLensY)
        }
    }

    private fun translateLive(text:String,x:Int,y:Int) {
        worker.execute {
            try {
                val pair=prefs.getString("overlay_pair","vi-ja")!!.split("-")
                val names=mapOf("vi" to "Vietnamese","ja" to "Japanese","en" to "English","zh" to "Chinese")
                val translated=TranslationClient.translate(SecureKeyStore.read(this),text,names[pair[0]]!!,names[pair[1]]!!)
                main.post { updateResult(text,translated,x,y) }
            } catch(e:Exception) {
                main.post { updateResult(text,e.message ?: "Không thể dịch",x,y) }
            } finally { busy.set(false) }
        }
    }

    private fun updateResult(original:String,translated:String,x:Int,y:Int) {
        if(resultCard==null) {
            val card=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL; setPadding(16,12,16,12)
                background=GradientDrawable().apply { setColor(if(lightTheme())0xF5FFFFFF.toInt() else 0xF51B1D22.toInt()); cornerRadius=18*d; setStroke(1,if(lightTheme())0xFFB8C8E8.toInt() else 0xFF526A9A.toInt()) }
            }
            sourceLabel=TextView(this).apply { textSize=12f; setTextColor(if(lightTheme())0xFF6F7785.toInt() else 0xFF9DA5B4.toInt()) }
            translatedLabel=TextView(this).apply { textSize=17f; setTextColor(if(lightTheme())0xFF171B22.toInt() else Color.WHITE); setPadding(0,8,0,0) }
            card.addView(sourceLabel); card.addView(translatedLabel)
            if (TextAccessibilityService.current?.hasEditableFocus() == true) {
                val actions=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.END; setPadding(0,(10*d).toInt(),0,0) }
                fun actionButton(label:String,callback:()->Unit)=TextView(this).apply {
                    text=label; textSize=13f; gravity=Gravity.CENTER; setTextColor(Color.WHITE)
                    background=GradientDrawable().apply{cornerRadius=12*d;setColor(0xFF303744.toInt())}
                    setPadding((16*d).toInt(),(9*d).toInt(),(16*d).toInt(),(9*d).toInt())
                    setOnClickListener{callback()}
                }
                actions.addView(actionButton("Đóng"){closeResult()})
                actions.addView(actionButton("Thay thế"){
                    val value=translatedLabel?.text?.toString().orEmpty()
                    val done=TextAccessibilityService.current?.replaceFocusedText(value)==true
                    Toast.makeText(this,if(done)"Đã thay văn bản." else "Ứng dụng này không cho phép thay văn bản.",Toast.LENGTH_SHORT).show()
                    if(done)closeResult()
                },LinearLayout.LayoutParams(-2,-2).apply{leftMargin=(8*d).toInt()})
                card.addView(actions)
            }
            resultParams=WindowManager.LayoutParams((min(340*d,resources.displayMetrics.widthPixels-24*d)).toInt(),WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT).apply {
                gravity=Gravity.TOP or Gravity.START
                this.x=(x-170*d).toInt().coerceIn((8*d).toInt(),(resources.displayMetrics.widthPixels-348*d).toInt().coerceAtLeast((8*d).toInt()))
                this.y=(y+26*d).toInt().coerceIn((36*d).toInt(),(resources.displayMetrics.heightPixels-190*d).toInt().coerceAtLeast((36*d).toInt()))
            }
            card.setOnTouchListener { _,event ->
                if(event.action==MotionEvent.ACTION_OUTSIDE){closeResult();true}else false
            }
            resultCard=card; wm.addView(card,resultParams)
        }
        sourceLabel?.text=original
        translatedLabel?.text=translated
        val weight=prefs.getInt("weight",0)
        translatedLabel?.setTypeface(null,if(weight==1)android.graphics.Typeface.BOLD else if(weight==2)android.graphics.Typeface.BOLD_ITALIC else android.graphics.Typeface.NORMAL)
        resultParams?.let { p ->
            p.x=(x-170*d).toInt().coerceIn((8*d).toInt(),(resources.displayMetrics.widthPixels-348*d).toInt().coerceAtLeast((8*d).toInt()))
            p.y=(y+26*d).toInt().coerceIn((36*d).toInt(),(resources.displayMetrics.heightPixels-190*d).toInt().coerceAtLeast((36*d).toInt()))
            try { resultCard?.let { wm.updateViewLayout(it,p) } } catch (_:Exception) {}
        }
    }

    private fun closeResult() {
        resultCard?.let { try { wm.removeView(it) } catch (_:Exception) {} }
        resultCard=null; sourceLabel=null; translatedLabel=null
    }

    private fun hideLens() {
        lens?.let { try { wm.removeView(it) } catch (_:Exception) {} }
        lens=null; lensParams=null
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        hideLens(); closeResult(); removePanel(); removeLanguagePanel(); removeBubble()
        bubble?.let { try { wm.removeView(it) } catch (_:Exception) {} }
        display?.release(); reader?.close(); projection?.stop()
        recognizers.forEach { try { it.close() } catch (_:Exception) {} }
        worker.shutdownNow()
        super.onDestroy()
    }

    private inner class LensView(context:Context):View(context) {
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND; strokeJoin=Paint.Join.ROUND }
        override fun onDraw(canvas:Canvas) {
            val cx=width/2f; val cy=height/2f
            // Compact magnifying-glass cursor: transparent lens, blue/cyan rim and short handle.
            paint.style=Paint.Style.FILL
            paint.color=0x33242B3A
            canvas.drawCircle(cx-3*d,cy-3*d,10*d,paint)
            paint.style=Paint.Style.STROKE
            paint.strokeWidth=2.5f*d
            paint.color=0xFF258BFF.toInt()
            canvas.drawCircle(cx-4*d,cy-4*d,10*d,paint)
            paint.color=0xFF21D6E8.toInt()
            canvas.drawArc(cx-14*d,cy-14*d,cx+6*d,cy+6*d,35f,95f,false,paint)
            paint.strokeWidth=4f*d
            paint.color=0xFF258BFF.toInt()
            canvas.drawLine(cx+4*d,cy+4*d,cx+17*d,cy+17*d,paint)
        }
    }
}
