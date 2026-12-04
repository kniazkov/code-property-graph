#include <cassert>

#define FLAG
#ifdef FLAG
#define OK 1
#else
#define OK 0
#endif

int main() {
    assert(OK == 1);
    return 0;
}
