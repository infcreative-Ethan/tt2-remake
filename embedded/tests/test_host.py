import ctypes as C
import pathlib, subprocess, tempfile, unittest
ROOT=pathlib.Path(__file__).resolve().parents[1]
class Frame(C.Structure):
    _fields_=[("pixels",C.POINTER(C.c_uint32)),("width",C.c_uint),("height",C.c_uint),("audio",C.POINTER(C.c_int16)),("audio_frames",C.c_size_t)]
class HostTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp=tempfile.TemporaryDirectory()
        d=pathlib.Path(cls.tmp.name)
        for src,out,libs in [(ROOT/"core_host.c",d/"host.so",["-ldl"]),(ROOT/"tests/mock_core.c",d/"mock.so",[])]:
            subprocess.run(["gcc","-std=c99","-Wall","-Wextra","-Werror","-fPIC","-shared",str(src),*libs,"-o",str(out)],check=True)
        cls.h=C.CDLL(str(d/"host.so"))
        h=cls.h;cls.core=str(d/"mock.so").encode();cls.dir=str(d).encode()
        h.tt2_open.argtypes=[C.c_char_p,C.c_char_p,C.c_void_p,C.c_size_t]
        h.tt2_step.argtypes=[C.c_uint,C.POINTER(Frame)]
        h.tt2_state_size.restype=C.c_size_t
        for x in ["tt2_save","tt2_load"]:getattr(h,x).argtypes=[C.c_void_p,C.c_size_t]
        h.tt2_fps.restype=h.tt2_sample_rate.restype=C.c_double
    @classmethod
    def tearDownClass(cls):cls.tmp.cleanup()
    def tearDown(self):self.h.tt2_close()
    def start(self,fmt):
        rom=b"NES\x1a"+bytes(11)+bytes([fmt])
        self.assertEqual(self.h.tt2_open(self.core,self.dir,rom,len(rom)),0)
    def step(self,mask=0):
        f=Frame();self.assertEqual(self.h.tt2_step(mask,C.byref(f)),0)
        self.assertEqual((f.width,f.height),(2,2))
        self.assertEqual(f.audio_frames,3)
        return list(f.pixels[:4]),list(f.audio[:6])
    def test_formats(self):
        for fmt in range(3):
            self.start(fmt);p,a=self.step()
            self.assertEqual(p,[0xff123456,0xffabcdef,0xff0000ff,0xffff0000] if fmt==1 else [0xffff0000,0xff00ff00,0xff0000ff,0xff000000])
            self.assertEqual(a,[1,0,1,2,3,4])
            self.assertAlmostEqual(self.h.tt2_fps(),60.1)
            self.assertEqual(self.h.tt2_sample_rate(),48000)
            self.h.tt2_close()
    def test_all_masks(self):
        self.start(1)
        for m in range(256):
            effective=m
            if m&48==48:effective&=~48
            if m&192==192:effective&=~192
            expected=((effective&1)<<8)|((effective&2)>>1)|(effective&252)
            _,a=self.step(m);self.assertEqual(a[1],expected)
    def test_state(self):
        self.start(1);self.step(1)
        n=self.h.tt2_state_size();s=C.create_string_buffer(n)
        self.assertEqual(n,4);self.assertEqual(self.h.tt2_save(s,n),0)
        expected=self.step(128);self.step(8)
        self.assertEqual(self.h.tt2_load(s,n),0);self.assertEqual(self.step(128),expected)
        self.assertNotEqual(self.h.tt2_load(s,n-1),0)
    def test_reject(self):
        self.assertNotEqual(self.h.tt2_open(b"/not/found",self.dir,b"x"*16,16),0)
        self.assertNotEqual(self.h.tt2_open(self.core,self.dir,b"x"*16,16),0)
        self.start(0)
        self.assertNotEqual(self.h.tt2_open(self.core,self.dir,b"x"*16,16),0)
        self.assertNotEqual(self.h.tt2_step(256,C.byref(Frame())),0)
if __name__=="__main__":unittest.main(verbosity=2)
