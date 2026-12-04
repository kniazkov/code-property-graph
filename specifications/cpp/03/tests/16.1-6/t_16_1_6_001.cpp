#include <cassert>

#if 0
#define OK 0
#elif 1
#define OK 1
#else
#define OK 2
#endif

int main() {
    assert(OK == 1);
    return 0;
}
