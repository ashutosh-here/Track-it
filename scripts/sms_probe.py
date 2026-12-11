#!/usr/bin/env python3
"""Probe which emulator console SMS commands reach the phone. Sample text only."""
import subprocess, sys, time, datetime
GSM = "@£$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞ\x1bÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà"
def sept(s): return [GSM.index(c) for c in s]
def pack(sv, skip=0):
    out=bytearray(); acc=0; bits=skip
    for v in sv:
        acc |= v<<bits; bits+=7
        while bits>=8: out.append(acc&0xff); acc>>=8; bits-=8
    if bits>0: out.append(acc&0xff)
    return bytes(out)
def bcd(n): return ((n%10)<<4)|(n//10)
def scts():
    t=datetime.datetime.utcnow()
    return bytes([bcd(t.year%100),bcd(t.month),bcd(t.day),bcd(t.hour),bcd(t.minute),bcd(t.second),0])
def addr_alpha(s):
    p=pack(sept(s)); return bytes([(len(s)*7+3)//4,0xD0])+p
def addr_num(n):
    d=n+("F" if len(n)%2 else "")
    b=bytes(int(d[i+1]+d[i],16) for i in range(0,len(d),2))
    return bytes([len(n),0x81])+b
def pdu(addr, body, smsc=True):
    sv=sept(body)
    b=(b"\x00" if smsc else b"")+b"\x04"+addr+b"\x00\x00"+scts()+bytes([len(sv)])+pack(sv)
    return b.hex().upper()
def adb(*a):
    r=subprocess.run(["adb",*a],capture_output=True,text=True,timeout=60)
    return (r.stdout+r.stderr).strip()
def inbox():
    return adb("shell","content","query","--uri","content://sms/inbox","--projection","address:body")
tests=[
 ("send-numeric", ["emu","sms","send","5551234","Probe one numeric send"]),
 ("send-alpha", ["emu","sms","send","VM-HDFCBK","Probe two alpha send"]),
 ("pdu-alpha-smsc", ["emu","sms","pdu",pdu(addr_alpha("VM-HDFCBK"),"Probe three pdu alpha smsc")]),
 ("pdu-num-smsc", ["emu","sms","pdu",pdu(addr_num("5551234"),"Probe four pdu numeric smsc")]),
 ("pdu-alpha-nosmsc", ["emu","sms","pdu",pdu(addr_alpha("VM-HDFCBK"),"Probe five pdu alpha nosmsc",False)]),
]
adb("logcat","-c")
for name,cmd in tests:
    print("==",name, " ".join(cmd)[:160]); print("  console:",adb(*cmd)[:300])
    time.sleep(8)
    print("  inbox:",inbox()[:800])
print("== radio/telephony log")
print(adb("logcat","-d","-b","all","-s","InboundSmsHandler:*","GsmInboundSmsHandler:*","SmsMessage:*","RILJ:*","RadioIndication:*","ImsSmsDispatcher:*","SMSDispatcher:*")[-6000:])
print("== console help sms"); print(adb("emu","help","sms")[:1500])
