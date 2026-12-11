#!/usr/bin/env python3
"""
Plays back a GL trace written by TraceGl (the game's own drawing, call for call) on Mesa's software OpenGL ES 3
through EGL with no screen, saving a PNG at each snapshot. Usage: replay.py trace.bin [outdir] [W H]
"""
import ctypes, os, struct, sys
import numpy as np
from PIL import Image

os.environ.setdefault("EGL_PLATFORM", "surfaceless")
path = sys.argv[1]
outdir = sys.argv[2] if len(sys.argv) > 2 else "/tmp/ws/shots"
W = int(sys.argv[3]) if len(sys.argv) > 3 else 1280
H = int(sys.argv[4]) if len(sys.argv) > 4 else 720
os.makedirs(outdir, exist_ok=True)

egl = ctypes.CDLL("libEGL.so.1"); gl = ctypes.CDLL("libGLESv2.so.2")
vp = ctypes.c_void_p
egl.eglGetDisplay.restype = vp; egl.eglGetDisplay.argtypes = [vp]
egl.eglInitialize.argtypes = [vp, vp, vp]
egl.eglChooseConfig.argtypes = [vp, vp, ctypes.POINTER(vp), ctypes.c_int, ctypes.POINTER(ctypes.c_int)]
egl.eglCreatePbufferSurface.restype = vp; egl.eglCreatePbufferSurface.argtypes = [vp, vp, vp]
egl.eglCreateContext.restype = vp; egl.eglCreateContext.argtypes = [vp, vp, vp, vp]
egl.eglMakeCurrent.argtypes = [vp] * 4
dpy = egl.eglGetDisplay(None); egl.eglInitialize(dpy, None, None)
attrs = (ctypes.c_int * 15)(0x3033, 1, 0x3040, 0x40, 0x3024, 8, 0x3023, 8, 0x3022, 8, 0x3025, 24, 0x3038, 0, 0)
cfg = vp(); n = ctypes.c_int()
egl.eglChooseConfig(dpy, attrs, ctypes.byref(cfg), 1, ctypes.byref(n))
surf = egl.eglCreatePbufferSurface(dpy, cfg, (ctypes.c_int * 5)(0x3057, W, 0x3056, H, 0x3038))
egl.eglBindAPI(0x30A0)
ctx = egl.eglCreateContext(dpy, cfg, None, (ctypes.c_int * 3)(0x3098, 3, 0x3038))
assert egl.eglMakeCurrent(dpy, surf, surf, ctx), "no GL ES 3 context"

F = ctypes.c_float; I = ctypes.c_int; U = ctypes.c_uint
gl.glGetUniformLocation.argtypes = [U, ctypes.c_char_p]
gl.glBindAttribLocation.argtypes = [U, U, ctypes.c_char_p]
gl.glVertexAttribPointer.argtypes = [U, I, U, ctypes.c_ubyte, I, vp]
for nm, k in (("glUniform1f", 1), ("glUniform2f", 2), ("glUniform3f", 3), ("glUniform4f", 4)):
    getattr(gl, nm).argtypes = [I] + [F] * k
gl.glClearColor.argtypes = [F] * 4
gl.glBufferData.argtypes = [U, ctypes.c_ssize_t, vp, U]
gl.glBufferSubData.argtypes = [U, ctypes.c_ssize_t, ctypes.c_ssize_t, vp]
gl.glTexImage2D.argtypes = [U, I, I, I, I, I, U, U, vp]
gl.glDrawElements.argtypes = [U, I, U, vp]
gl.glDrawElementsInstanced.argtypes = [U, I, U, vp, I]
gl.glUniformMatrix4fv.argtypes = [I, I, ctypes.c_ubyte, vp]
gl.glUniformMatrix3fv.argtypes = [I, I, ctypes.c_ubyte, vp]
gl.glGetString.restype = ctypes.c_char_p

data = open(path, "rb").read()
pos = 0


def ri():
    global pos
    v = struct.unpack_from("<i", data, pos)[0]; pos += 4; return v


def rf():
    global pos
    v = struct.unpack_from("<f", data, pos)[0]; pos += 4; return v


def rs():
    global pos
    n = ri(); v = data[pos:pos + n]; pos += n; return v


def rb():
    global pos
    n = ri()
    if n < 0: return None
    v = data[pos:pos + n]; pos += n; return v


shaders = {}; progs = {}; bufs = {0: 0}; vaos = {0: 0}; texs = {0: 0}; fbs = {0: 0}; rbs = {0: 0}
locs = {}; cur_prog = 0; shader_src = {}


def gen(fn):
    v = U(); fn(1, ctypes.byref(v)); return v.value


errors = 0
while pos < len(data):
    o = data[pos]; pos += 1
    if o == 1:
        t = ri(); k = ri(); shaders[k] = gl.glCreateShader(t)
    elif o == 2:
        k = ri(); s = rs(); shader_src[k] = s
        p = ctypes.c_char_p(s); ln = ctypes.c_int(len(s))
        gl.glShaderSource(shaders[k], 1, ctypes.byref(p), ctypes.byref(ln))
    elif o == 3:
        k = ri(); gl.glCompileShader(shaders[k])
        ok = ctypes.c_int(); gl.glGetShaderiv(shaders[k], 0x8B81, ctypes.byref(ok))
        if not ok.value:
            log = ctypes.create_string_buffer(8192); gl.glGetShaderInfoLog(shaders[k], 8192, None, log)
            src = shader_src[k].decode().split("\n")
            print("SHADER ERROR:\n" + log.value.decode())
            for ln_ in log.value.decode().split("\n"):
                try:
                    num = int(ln_.split(":")[2])
                    print("   >", num, src[num - 1])
                except Exception:
                    pass
            errors += 1
    elif o == 4:
        gl.glDeleteShader(shaders.pop(ri()))
    elif o == 5:
        k = ri(); progs[k] = gl.glCreateProgram()
    elif o == 6:
        p = ri(); s = ri(); gl.glAttachShader(progs[p], shaders[s])
    elif o == 7:
        p = ri(); idx = ri(); nm = rs(); gl.glBindAttribLocation(progs[p], idx, nm)
    elif o == 8:
        p = ri(); gl.glLinkProgram(progs[p])
        ok = ctypes.c_int(); gl.glGetProgramiv(progs[p], 0x8B82, ctypes.byref(ok))
        if not ok.value:
            log = ctypes.create_string_buffer(8192); gl.glGetProgramInfoLog(progs[p], 8192, None, log)
            print("LINK ERROR:", log.value.decode()); errors += 1
    elif o == 9:
        p = ri(); cur_prog = p; gl.glUseProgram(progs.get(p, 0))
    elif o == 10:
        p = ri(); nm = rs(); k = ri(); locs[k] = gl.glGetUniformLocation(progs[p], nm)
    elif o == 11:
        l = ri(); v = ri(); gl.glUniform1i(locs[l], v)
    elif o == 12:
        l = ri(); gl.glUniform1f(locs[l], rf())
    elif o == 13:
        l = ri(); a = rf(); b = rf(); gl.glUniform2f(locs[l], a, b)
    elif o == 14:
        l = ri(); a = rf(); b = rf(); c = rf(); gl.glUniform3f(locs[l], a, b, c)
    elif o == 15:
        l = ri(); a = rf(); b = rf(); c = rf(); d = rf(); gl.glUniform4f(locs[l], a, b, c, d)
    elif o == 16:
        l = ri(); m = (ctypes.c_float * 9)(*[rf() for _ in range(9)]); gl.glUniformMatrix3fv(locs[l], 1, 0, m)
    elif o == 17:
        l = ri(); m = (ctypes.c_float * 16)(*[rf() for _ in range(16)]); gl.glUniformMatrix4fv(locs[l], 1, 0, m)
    elif o == 18:
        l = ri(); cnt = ri(); m = (ctypes.c_float * (cnt * 4))(*[rf() for _ in range(cnt * 4)]); gl.glUniform4fv(locs[l], cnt, m)
    elif o == 20:
        k = ri(); bufs[k] = gen(gl.glGenBuffers)
    elif o == 21:
        t = ri(); k = ri(); gl.glBindBuffer(t, bufs[k])
    elif o == 22:
        t = ri(); size = ri(); b = rb(); usage = ri()
        gl.glBufferData(t, size, b if b is not None else None, usage)
    elif o == 23:
        t = ri(); off = ri(); b = rb(); gl.glBufferSubData(t, off, len(b), b)
    elif o == 24:
        k = ri(); v = U(bufs.pop(k)); gl.glDeleteBuffers(1, ctypes.byref(v))
    elif o == 25:
        k = ri(); vaos[k] = gen(gl.glGenVertexArrays)
    elif o == 26:
        gl.glBindVertexArray(vaos[ri()])
    elif o == 27:
        k = ri(); v = U(vaos.pop(k)); gl.glDeleteVertexArrays(1, ctypes.byref(v))
    elif o == 28:
        gl.glEnableVertexAttribArray(ri())
    elif o == 29:
        i_ = ri(); size = ri(); t = ri(); nrm = ri(); stride = ri(); off = ri()
        gl.glVertexAttribPointer(i_, size, t, nrm, stride, vp(off))
    elif o == 30:
        i_ = ri(); d = ri(); gl.glVertexAttribDivisor(i_, d)
    elif o == 31:
        k = ri(); texs[k] = gen(gl.glGenTextures)
    elif o == 32:
        t = ri(); k = ri(); gl.glBindTexture(t, texs[k])
    elif o == 33:
        gl.glActiveTexture(ri())
    elif o == 34:
        t = ri(); lv = ri(); ifmt = ri(); w = ri(); h = ri(); fmt = ri(); ty = ri(); b = rb()
        gl.glTexImage2D(t, lv, ifmt, w, h, 0, fmt, ty, b)
    elif o == 35:
        t = ri(); pn = ri(); v = ri(); gl.glTexParameteri(t, pn, v)
    elif o == 36:
        gl.glGenerateMipmap(ri())
    elif o == 37:
        k = ri(); v = U(texs.pop(k)); gl.glDeleteTextures(1, ctypes.byref(v))
    elif o == 40:
        k = ri(); fbs[k] = gen(gl.glGenFramebuffers)
    elif o == 41:
        gl.glBindFramebuffer(0x8D40, fbs[ri()])
    elif o == 42:
        a = ri(); tt = ri(); tex = ri(); lv = ri(); gl.glFramebufferTexture2D(0x8D40, a, tt, texs[tex], lv)
    elif o == 43:
        a = ri(); r_ = ri(); gl.glFramebufferRenderbuffer(0x8D40, a, 0x8D41, rbs[r_])
    elif o == 44:
        st = gl.glCheckFramebufferStatus(0x8D40)
        if st != 0x8CD5: print("framebuffer incomplete: 0x%x" % st); errors += 1
    elif o == 45:
        k = ri(); v = U(fbs.pop(k)); gl.glDeleteFramebuffers(1, ctypes.byref(v))
    elif o == 46:
        k = ri(); rbs[k] = gen(gl.glGenRenderbuffers)
    elif o == 47:
        r_ = ri(); fmt = ri(); w = ri(); h = ri()
        gl.glBindRenderbuffer(0x8D41, rbs[r_]); gl.glRenderbufferStorage(0x8D41, fmt, w, h)
    elif o == 48:
        k = ri(); v = U(rbs.pop(k)); gl.glDeleteRenderbuffers(1, ctypes.byref(v))
    elif o == 49:
        fa = ri(); fb_ = ri(); sw = ri(); sh = ri(); dw = ri(); dh = ri()
        gl.glBindFramebuffer(0x8CA8, fbs[fa]); gl.glBindFramebuffer(0x8CA9, fbs[fb_])
        gl.glBlitFramebuffer(0, 0, sw, sh, 0, 0, dw, dh, 0x100, 0x2600)
        gl.glBindFramebuffer(0x8D40, fbs[fb_])
    elif o == 50:
        x = ri(); y = ri(); w = ri(); h = ri(); gl.glViewport(x, y, w, h)
    elif o == 51:
        r_ = rf(); g_ = rf(); b_ = rf(); a_ = rf(); gl.glClearColor(r_, g_, b_, a_)
    elif o == 52:
        gl.glClear(ri())
    elif o == 53:
        gl.glEnable(ri())
    elif o == 54:
        gl.glDisable(ri())
    elif o == 55:
        s_ = ri(); d_ = ri(); gl.glBlendFunc(s_, d_)
    elif o == 56:
        gl.glDepthMask(ri())
    elif o == 57:
        gl.glDepthFunc(ri())
    elif o == 58:
        gl.glCullFace(ri())
    elif o == 59:
        m = ri(); f_ = ri(); c = ri(); gl.glDrawArrays(m, f_, c)
    elif o == 60:
        m = ri(); c = ri(); t = ri(); off = ri(); gl.glDrawElements(m, c, t, vp(off))
    elif o == 61:
        pass
    elif o == 62:
        m = ri(); c = ri(); t = ri(); off = ri(); n = ri(); gl.glDrawElementsInstanced(m, c, t, vp(off), n)
    elif o == 70:
        nm = rs().decode()
        gl.glBindFramebuffer(0x8D40, 0)
        buf = (ctypes.c_ubyte * (W * H * 4))()
        gl.glReadPixels(0, 0, W, H, 0x1908, 0x1401, buf)
        img = np.frombuffer(buf, np.uint8).reshape(H, W, 4)[::-1, :, :3]
        Image.fromarray(img).save(os.path.join(outdir, nm + ".png"))
        e = gl.glGetError()
        print("saved", nm, "(gl error 0x%x)" % e if e else "")
    else:
        sys.exit("unknown op %d at %d" % (o, pos))
print("done", "errors:", errors)
