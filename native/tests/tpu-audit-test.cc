#include "../tpu-audit.cc"
#include <cassert>
#include <iostream>
struct Ints { int size;int data[4]; } replaced{4,{0,1,2,3}},planBefore{4,{0,1,2,3}},planAfter{1,{10}};
static bool ready=false,failPrepare=false,zero=false;
static TfLiteDelegate target{};
static TfLiteNode node{};
static TfLiteRegistration registration{};
static TfLiteDelegateParams parameters{};
static TfLiteStatus GetPlan(TfLiteContext*,TfLiteIntArray** p) { *p=reinterpret_cast<TfLiteIntArray*>(ready?&planAfter:&planBefore);return kTfLiteOk; }
static TfLiteStatus GetNode(TfLiteContext*,int,TfLiteNode** n,TfLiteRegistration** r) { *n=&node;*r=&registration;return kTfLiteOk; }
static TfLiteStatus DelegatePrepare(TfLiteContext*,TfLiteDelegate* d) { assert(d==&target);ready=true;node.delegate=zero?nullptr:d;return failPrepare?kTfLiteError:kTfLiteOk; }
int main() {
 TfLiteContext ctx{};ctx.GetExecutionPlan=GetPlan;ctx.GetNodeAndRegistration=GetNode;
 target.Prepare=DelegatePrepare;parameters.nodes_to_replace=reinterpret_cast<TfLiteIntArray*>(&replaced);node.builtin_data=&parameters;
 Audit s;s.target=&target;s.wrapper.data_=&s;
 assert(Prepare(&ctx,&s.wrapper)==kTfLiteOk);assert(s.partitions==1);assert(s.operators==4);
 zero=true;assert(Prepare(&ctx,&s.wrapper)==kTfLiteOk);assert(s.partitions==0 && s.operators==0);
 failPrepare=true;assert(Prepare(&ctx,&s.wrapper)==kTfLiteError);assert(s.preparation_status==kTfLiteError);
 std::cout << "PASS: named-delegate forwarding, partition/operator counts, zero-offload rejection and preparation failure\n";
}
