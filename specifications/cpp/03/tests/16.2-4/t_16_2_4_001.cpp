#include <cassert>

#define HEADER "helper.h"
#include HEADER

int main() {
    assert(HELPER_VALUE == 4);
    return 0;
}
