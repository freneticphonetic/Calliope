from pathlib import Path
import sys
r=Path(sys.argv[1])
p=r/'sherpa-onnx/csrc/session.cc';s=p.read_text().replace('#include <algorithm>','#include <algorithm>\n#include <cstdlib>\n#include <unordered_map>')
s=s.replace('sess_opts.SetInterOpNumThreads(num_threads);','''sess_opts.SetInterOpNumThreads(1);
  sess_opts.SetExecutionMode(ExecutionMode::ORT_SEQUENTIAL);
  sess_opts.SetGraphOptimizationLevel(GraphOptimizationLevel::ORT_ENABLE_ALL);
  // Let the scheduler reclaim idle CPU time instead of spinning worker pools.
  sess_opts.AddConfigEntry("session.intra_op.allow_spinning", "0");
  sess_opts.AddConfigEntry("session.inter_op.allow_spinning", "0");
  const char *profile_prefix = std::getenv("CALLIOPE_PROFILE_PREFIX");
  if (profile_prefix && profile_prefix[0]) sess_opts.EnableProfiling(profile_prefix);''')
s=s.replace('sess_opts.AppendExecutionProvider("XNNPACK");','''sess_opts.SetIntraOpNumThreads(1);
        sess_opts.AppendExecutionProvider("XNNPACK", {{"intra_op_num_threads", std::to_string(num_threads)}});''')
s=s.replace('uint32_t nnapi_flags = 0;','uint32_t nnapi_flags = NNAPI_FLAG_CPU_DISABLED;')
p.write_text(s)
p=r/'sherpa-onnx/jni/CMakeLists.txt';s=p.read_text().replace('  jni.cc','  calliope-control.cc\n  jni.cc');s+='\nif(ANDROID)\n target_link_libraries(sherpa-onnx-jni android neuralnetworks log)\nendif()\n';p.write_text(s)
