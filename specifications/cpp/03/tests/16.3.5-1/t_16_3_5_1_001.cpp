#include <cassert>

#define X 1
#undef X
#define X 2

int main() {
    assert(X == 2);
    return 0;
}
