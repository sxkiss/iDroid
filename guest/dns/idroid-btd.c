// A stand-in for bluetoothd: same MachServices names, an XPC listener that answers
// every message with an error dictionary (XPC_CONNECTION-level failure), so a client
// waiting for the bluetooth state (the settings app's tile) gets a reply instead of
// hanging on a service that exits — no bluetooth hardware ever answers here.
#include <dispatch/dispatch.h>
#include <stdio.h>
#include <string.h>
#include <xpc/xpc.h>

extern xpc_connection_t mach_listener(const char*, dispatch_queue_t, uint64_t)
    __asm__("_xpc_connection_create_mach_service");

int main(int argc, char** argv) {
  // The fwprep job passes every MachServices name; listen on each.
  for (int i = 1; i < argc; ++i) {
    xpc_connection_t listener = mach_listener(argv[i], NULL, XPC_CONNECTION_MACH_SERVICE_LISTENER);
    xpc_connection_set_event_handler(listener, ^(xpc_object_t peer) {
      if (xpc_get_type(peer) != XPC_TYPE_CONNECTION) return;
      xpc_connection_set_event_handler(peer, ^(xpc_object_t request) {
        if (xpc_get_type(request) != XPC_TYPE_DICTIONARY) return;
        // The dictionary reply marks the connection-level failure the XPC runtime
        // turns into a handler error event: the caller moves on instead of waiting.
        xpc_object_t reply = xpc_dictionary_create_reply(request);
        if (reply) {
          xpc_dictionary_set_int64(reply, "error", 1);
          xpc_connection_send_message(peer, reply);
          xpc_release(reply);
        }
      });
      xpc_connection_resume(peer);
    });
    xpc_connection_resume(listener);
    fprintf(stderr, "idroid-btd: listening on %s\n", argv[i]);
  }
  dispatch_main();
}
