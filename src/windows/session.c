/* A single synchronous save batch owns this slot. Session serializes all JNI
 * calls and releases the handle on normal and exceptional exits. No Java
 * object holds a native pointer or an earlier ownership decision. */
#define WIN32_LEAN_AND_MEAN
#define _WIN32_WINNT 0x0A00
#include <windows.h>
#include <jni.h>
#include <stddef.h>

/* Windows SDK 26100 FILE_STAT_BASIC_INFORMATION. Older MinGW headers
 * omit this query. An OS without the import keeps the ordinary Java reader. */
typedef struct {
    LARGE_INTEGER id, created, accessed, written, changed, allocated, length;
    DWORD attributes, reparse, links, device, characteristics, reserved;
    LARGE_INTEGER volume;
    FILE_ID_128 key;
} NameInfo;
_Static_assert(sizeof(NameInfo)==104 && offsetof(NameInfo,key)==88,"Windows file stat ABI");
_Static_assert(sizeof(jchar)==sizeof(WCHAR) && sizeof(jlong)==8,"JNI ABI");
__declspec(dllimport) BOOL WINAPI GetFileInformationByName(PCWSTR,int,void *,ULONG);
enum { BASIC_BY_NAME=3, DISK_DEVICE=7, REMOTE_DEVICE=0x10 };

static HANDLE file;
static FILE_ID_INFO identity;
static LONGLONG change;

static void release(void) {
    if (file) CloseHandle(file);
    file=NULL;
}

static int matches(const WCHAR *path) {
    NameInfo info;
    if (!GetFileInformationByName(path,BASIC_BY_NAME,&info,sizeof info) ||
        info.length.QuadPart!=8 || info.device!=DISK_DEVICE ||
        (info.characteristics & REMOTE_DEVICE) ||
        (info.attributes & (FILE_ATTRIBUTE_REPARSE_POINT|FILE_ATTRIBUTE_DIRECTORY|FILE_ATTRIBUTE_OFFLINE)) ||
        info.changed.QuadPart!=change ||
        (ULONGLONG)info.volume.QuadPart!=identity.VolumeSerialNumber) return 0;
    for (int i=0;i<16;i++) if (info.key.Identifier[i]!=identity.FileId.Identifier[i]) return 0;
    return 1;
}

static int acquire(const WCHAR *path) {
    WCHAR root[]={path[0],L':',L'\\',0};
    if (path[1]!=L':' || path[2]!=L'\\' || GetDriveTypeW(root)!=DRIVE_FIXED) return 0;
    HANDLE h=CreateFileW(path,GENERIC_READ,FILE_SHARE_READ|FILE_SHARE_WRITE|FILE_SHARE_DELETE,
                         NULL,OPEN_EXISTING,FILE_FLAG_OPEN_REPARSE_POINT,NULL);
    if (h==INVALID_HANDLE_VALUE) return 0;
    file=h;
    FILE_BASIC_INFO info;
    if (!GetFileInformationByHandleEx(h,FileIdInfo,&identity,sizeof identity) ||
        !GetFileInformationByHandleEx(h,FileBasicInfo,&info,sizeof info)) return 0;
    change=info.ChangeTime.QuadPart;
    int valid=0;
    for (int i=0;i<16;i++) valid|=identity.FileId.Identifier[i];
    return valid && identity.VolumeSerialNumber && change;
}

__declspec(dllexport) void JNICALL Java_dev_boron_Session_release(JNIEnv *env,jclass type) {
    (void)env;
    (void)type;
    release();
}

__declspec(dllexport) jboolean JNICALL Java_dev_boron_Session_read(
        JNIEnv *env,jclass type,jstring name,jbyteArray out) {
    (void)type;
    if (!name || !out || (*env)->GetArrayLength(env,out)!=8) return JNI_FALSE;
    jsize n=(*env)->GetStringLength(env,name);
    if (n<4 || n>=MAX_PATH) return JNI_FALSE;
    WCHAR path[MAX_PATH];
    (*env)->GetStringRegion(env,name,0,n,(jchar *)path);
    if ((*env)->ExceptionCheck(env)) return JNI_FALSE;
    for (int i=0;i<n;i++) if (!path[i] || (i>1 && path[i]==L':')) return JNI_FALSE;
    path[n]=0;

    OVERLAPPED at={0};
    jbyte token[8];
    DWORD actual;
    if ((!file && !acquire(path)) || !matches(path) ||
        !ReadFile(file,token,8,&actual,&at) || actual!=8 || !matches(path)) {
        release();
        return JNI_FALSE;
    }
    (*env)->SetByteArrayRegion(env,out,0,8,token);
    return JNI_TRUE;
}
