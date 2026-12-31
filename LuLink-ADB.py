"""Start one LuLink session using an already authorized Android wireless debugging connection."""
import sys, socket, subprocess, time, hashlib, re, tempfile, zipfile, pathlib

def main(serial):
    def adb(*args):
        return subprocess.check_output(['adb','-s',serial,*args],timeout=30).decode().strip()
    path=adb('shell','pm','path','dev.luqi.link').splitlines()[0].removeprefix('package:')
    with tempfile.TemporaryDirectory() as tmp:
        apk=pathlib.Path(tmp)/'host.apk'
        adb('pull',path,str(apk))
        data=zipfile.ZipFile(apk).read('assets/server.jar')
        if hashlib.sha256(data).hexdigest()!='7adb82c9634e015df3b34d7eef44a2a0fde4cd2a5d302a886e438e47f15c1739':
            raise RuntimeError('scrcpy 5.1 checksum mismatch')
        jar=pathlib.Path(tmp)/'server.jar'
        jar.write_bytes(data)
        port=adb('forward','tcp:0','localabstract:lulink_adb_v1')
        try:
            print('请在 iPhone 上点击连接，等待 120 秒…',flush=True)
            deadline=time.monotonic()+120
            while time.monotonic()<deadline:
                try:
                    with socket.create_connection(('127.0.0.1',int(port)),2) as c:
                        line=c.makefile('rb').readline(32)
                    m=re.fullmatch(rb'([0-7][0-9a-f]{7}) ([0-6])\n',line)
                    if m:break
                except OSError:pass
                time.sleep(.6)
            else:raise TimeoutError('未收到已配对的 LuLink 会话')
        finally:adb('forward','--remove','tcp:'+port)
        sid=m[1].decode()
        q=int(m[2])
        fps=[30,60,30,60,120,144,185][q]
        rate=[3500,8000,3500,8000,16000,20000,26000][q]*1000
        remote='/data/local/tmp/lulink-'+sid+'.jar'
        adb('push',str(jar),remote)
        try:
            adb('shell','chmod','400',remote)
            subprocess.run(['adb','-s',serial,'shell','CLASSPATH='+remote,'app_process','/','com.genymobile.scrcpy.Server','5.1','scid='+sid,'audio=false','send_device_meta=false','send_dummy_byte=false','clipboard_autosync=false','keep_active=true','max_size='+str(1280 if fps==30 else 1920),'max_fps='+str(fps),'video_bit_rate='+str(rate)],check=True)
        finally:adb('shell','rm','-f',remote)
if __name__=='__main__':
    if len(sys.argv)!=2:sys.exit('python LuLink-ADB.py <adb devices 中已授权的设备序列号>')
    main(sys.argv[1])
