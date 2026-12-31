package dev.luqi.link;
final class Peer {
    // scrcpy 5.1 Server.dropRootPrivileges runs before DesktopConnection.open.
    static boolean allowed(int uid,int pid,int otherUid,int otherPid){
        return (uid==2000 || uid==0) && pid>0 && uid==otherUid && pid==otherPid;
    }
}
