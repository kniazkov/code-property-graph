#include <cassert>

const int x = 12;

int main() {
    enum { x = x };
    assert(x == 12);
    return 0;
}
