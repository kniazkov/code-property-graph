#include <cassert>
#include <climits>

#if INT_MAX > 0
#define OK 1
#else
#define OK 0
#endif

int main() {
    assert(OK == 1);
    return 0;
}
