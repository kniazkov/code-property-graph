#include <cassert>

#define FIRST(a, b) (a)

int main() {
    assert(FIRST(1, 2) == 1);
    return 0;
}
