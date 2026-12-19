#include "hgh.h"
#include <assert.h>
int main(void){
 assert(hgh_port(0)==987 && hgh_port(1)==9302);
 assert(strstr(hgh_search(1),"00030010"));
 assert(hgh_status("HTTP/1.1 200 Ok\nhost-id:a")==200);
 assert(hgh_status("HTTP/1.1 620 Server Standby\nhost-id:b")==620);
 assert(!hgh_status("HTTP/1.1 200 OK") && !hgh_status(NULL));
}
