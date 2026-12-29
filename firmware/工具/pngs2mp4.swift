// pngs2mp4 输出.mp4 帧率 每帧高 长图1.png 长图2.png …：长图从上到下每段是一帧
import AVFoundation
import ImageIO
let a=CommandLine.arguments, fps=Int32(a[2])!, H=Int(a[3])!, W=1280, out=URL(fileURLWithPath:a[1]); try? FileManager.default.removeItem(at:out)
let w=try! AVAssetWriter(outputURL:out,fileType:.mp4), v=AVAssetWriterInput(mediaType:.video,outputSettings:[AVVideoCodecKey:AVVideoCodecType.h264,AVVideoWidthKey:W,AVVideoHeightKey:H,AVVideoCompressionPropertiesKey:[AVVideoAverageBitRateKey:9_000_000]])
let ad=AVAssetWriterInputPixelBufferAdaptor(assetWriterInput:v,sourcePixelBufferAttributes:[kCVPixelBufferPixelFormatTypeKey as String:kCVPixelFormatType_32BGRA,kCVPixelBufferWidthKey as String:W,kCVPixelBufferHeightKey as String:H])
w.add(v); w.startWriting(); w.startSession(atSourceTime:.zero); var n:Int64=0
for f in a[4...] { autoreleasepool {
  let s=CGImageSourceCreateWithURL(URL(fileURLWithPath:f) as CFURL,nil)!, im=CGImageSourceCreateImageAtIndex(s,0,nil)!
  for k in 0..<im.height/H { while !v.isReadyForMoreMediaData { usleep(1000) }
    var p:CVPixelBuffer?; CVPixelBufferPoolCreatePixelBuffer(nil,ad.pixelBufferPool!,&p); let b=p!; CVPixelBufferLockBaseAddress(b,[])
    let c=CGContext(data:CVPixelBufferGetBaseAddress(b),width:W,height:H,bitsPerComponent:8,bytesPerRow:CVPixelBufferGetBytesPerRow(b),space:CGColorSpace(name:CGColorSpace.sRGB)!,bitmapInfo:CGImageAlphaInfo.premultipliedFirst.rawValue|CGBitmapInfo.byteOrder32Little.rawValue)!
    c.draw(im.cropping(to:CGRect(x:0,y:k*H,width:W,height:H))!,in:CGRect(x:0,y:0,width:W,height:H)); CVPixelBufferUnlockBaseAddress(b,[]); ad.append(b,withPresentationTime:CMTime(value:n,timescale:fps)); n+=1 } } }
v.markAsFinished(); let e=DispatchSemaphore(value:0); w.finishWriting{e.signal()}; e.wait(); print(w.status == .completed ? "完成 \(n) 帧":"失败 \(String(describing:w.error))")
