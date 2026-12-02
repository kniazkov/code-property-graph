#include <cassert>

int main() {
    int x = 0;
    goto skip;
    x = 1;
skip:
    x = x + 2;
    assert(x == 2);
    return 0;
}
