import SwiftUI

struct Fullscreen: View {
    @ObservedObject var link: Link
    @AppStorage("cropVideo") private var fill = false
    @AppStorage("toolsHeight") private var offset = 0.5
    @State private var collapsed = true
    @State private var activity = 0
    @AppStorage("rotateMirror") private var autoRotate = true
    @AppStorage("reverseMirror") private var reverse = false
    @State private var down = false
    @GestureState private var drag: CGFloat = 0
    @State private var unlockHelp = false
    @State private var stats = false

    private func action(_ icon:String,_ name:String,_ perform:@escaping ()->Void) -> some View {
        Button(action:{activity += 1; perform()}) {
            Image(systemName:icon).frame(width:42,height:44).contentShape(Rectangle())
        }.accessibilityLabel(name)
    }
    private var tools: some View {
        VStack(spacing:0) {
            if collapsed {
                Button { collapsed = false; activity += 1 } label: {
                    Capsule().fill(.white.opacity(0.48)).frame(width:4,height:38)
                        .frame(width:28,height:60).contentShape(Rectangle())
                }.accessibilityLabel("展开控制栏")
            } else {
                action("chevron.right","收起"){collapsed = true}
            }
            if !collapsed {
                Divider().frame(width:22).overlay(.white.opacity(0.35))
                action("arrow.uturn.left","返回"){link.send(Data([0,4]))}
                action("circle","主页"){link.send(Data([0,3]))}
                action("square.on.square","最近任务"){link.send(Data([0,187]))}
                Menu {
                    Text(link.assisted ? "ADB 画面 · 兼容触控" : link.message)
                    Text("接收 \(link.received) FPS")
                    Button(autoRotate ? "关闭自动旋转" : "跟随安卓旋转"){autoRotate.toggle()}
                    Button("翻转画面 180°"){reverse.toggle()}
                    Button(fill ? "显示完整画面" : "铺满屏幕（裁边）"){ fill.toggle() }
                    Button(stats ? "隐藏帧率" : "显示帧率"){stats.toggle()}
                    Button("锁屏黑屏帮助"){unlockHelp = true}
                    Button("唤醒安卓"){link.wake()}
                    if link.hasPassword { Button("输入密码解锁"){link.unlockNow()} }
                    Button("关闭安卓实体屏"){link.send(Data([10,0]))}
                    Button("刷新画面"){link.recoverVideo()}
                    if link.adb == nil { Button("重新连接"){link.connect()} }
                    Button("断开连接",role:.destructive){link.stop()}
                } label: {Image(systemName:"ellipsis").frame(width:42,height:44).contentShape(Rectangle())}
            }
        }
        .buttonStyle(.plain).font(.system(size:17,weight:.medium))
        .foregroundStyle(.white.opacity(0.92)).shadow(color:.black.opacity(0.6),radius:2)
        .background(.black.opacity(collapsed ? 0 : 0.37),in:Capsule())
        .overlay(Capsule().stroke(.white.opacity(collapsed ? 0 : 0.2),lineWidth:0.7))
    }
    var body: some View {
        GeometryReader { g in
            let src = link.size
            let turn = autoRotate && (g.size.width > g.size.height) != (src.width > src.height)
            let w = turn ? g.size.height : g.size.width
            let h = turn ? g.size.width : g.size.height
            let angle:Double = (turn ? (src.width > src.height ? 90 : -90) : 0) + (reverse ? 180 : 0)
            let sx = w/max(1,src.width)
            let sy = h/max(1,src.height)
            let sameAxis = (w > h) == (src.width > src.height)
            let scale = fill && sameAxis ? max(sx,sy) : min(sx,sy)
            let box = CGSize(width:src.width*scale,height:src.height*scale)
            let margin:CGFloat = collapsed ? 30 : 118
            let travel = max(0,h-2*margin)
            let center = min(h-margin,max(margin,margin+travel*CGFloat(offset)+drag))
            ZStack {
                Color.black
                Monitor(layer:link.video.layer)
                    .frame(width:box.width,height:box.height)
                    .allowsHitTesting(false)
                    .position(x:w/2,y:h/2)
                Color.clear.contentShape(Rectangle())
                    .gesture(DragGesture(minimumDistance:0).onChanged { v in
                        let p = CGPoint(x:v.location.x-(w-box.width)/2,y:v.location.y-(h-box.height)/2)
                        if !down && !CGRect(origin:.zero,size:box).contains(p) {return}
                        link.touch(down ? 2 : 0,p,box)
                        down = true
                    }.onEnded { v in
                        guard down else {return}
                        link.touch(1,CGPoint(x:v.location.x-(w-box.width)/2,y:v.location.y-(h-box.height)/2),box)
                        down = false
                    })
                if stats || !link.health.isEmpty {
                    Text(link.health.isEmpty ? "\(link.received) FPS" : link.health)
                        .font(.caption.monospacedDigit()).foregroundStyle(.white)
                        .padding(8).background(.black.opacity(0.5),in:Capsule())
                        .position(x:w/2,y:h-45).allowsHitTesting(false)
                }
                tools
                    .simultaneousGesture(DragGesture(minimumDistance:12,coordinateSpace:.global)
                        .updating($drag){v,state,_ in state=v.translation.height}
                        .onEnded {v in
                            activity += 1
                            if travel>0 {offset = min(1,max(0,offset+Double(v.translation.height/travel)))}
                        }).position(x:w - (collapsed ? 15 : (w>h ? 68 : 29)),y:center)
            }.frame(width:w,height:h).clipped()
            .rotationEffect(.degrees(angle))
            .position(x:g.size.width/2,y:g.size.height/2)
            .onChange(of:box){_,_ in down=false}
            .onChange(of:src){_,_ in down=false;collapsed=true;fill=false}
            .onChange(of:angle){_,_ in down=false}
            .task(id:activity) {
                guard !collapsed else {return}
                do {try await Task.sleep(for:.seconds(5))} catch {return}
                collapsed = true
            }
        }
        .alert("锁屏时画面变黑",isPresented:$unlockHelp) {
            Button("唤醒安卓"){link.wake()}
            if link.hasPassword { Button("输入密码解锁"){link.unlockNow()} }
            Button("已在安卓解锁，刷新画面"){link.recoverVideo()}
            Button("关闭",role:.cancel){}
        } message: {
            Text("系统会隐藏密码界面。可在主页保存锁屏密码后自动输入，或在此手动解锁。密码只保存在本机钥匙串，不随画面传输。")
        }
        .ignoresSafeArea().statusBarHidden(true).persistentSystemOverlays(.hidden)
        .environment(\.colorScheme,.dark)
    }
}
