"""Minimal RFB client to verify the guest socket actually delivers pixels."""
import socket
import struct

with socket.socket(socket.AF_UNIX) as client:
    client.settimeout(850)
    client.connect('display.sock')
    stream = client.makefile('rb')
    def read(size):
        data = stream.read(size)
        if len(data) != size: raise EOFError()
        return data
    version = read(12)
    assert version == b'RFB 003.008\n'
    client.sendall(version)
    assert 1 in read(read(1)[0])
    client.sendall(b'\x01')
    assert read(4) == bytes(4)
    client.sendall(b'\x01')
    w,h = struct.unpack('>HH', read(4))
    assert (w,h)==(1280,800)
    read(16)
    read(int.from_bytes(read(4),'big'))
    client.sendall(struct.pack('>BBHi',2,0,1,0))
    while True:
        client.sendall(struct.pack('>BBHHHH',3,0,0,0,w,h))
        kind = read(1)
        assert kind == bytes(1)
        read(1)
        count = int.from_bytes(read(2),'big')
        seen = set()
        for _ in range(count):
            x,y,width,height,encoding = struct.unpack('>HHHHi',read(12))
            assert encoding==0 and x+width<=w and y+height<=h
            block = read(4*width*height)
            seen.update(block[::256])
        if len(seen)>10:
            print('PASS private display, 1280x800 with visible pixels',flush=True)
            # Leave the connection open while the desktop finishes starting.
            while stream.read(1024): pass
            break
        import time
        time.sleep(4)
