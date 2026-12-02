#include <cassert>

int main() {
    int a = 1, b = 2;
    int r = true ? a : b;
    assert(r == 1);
    int s = false ? a : b;
    assert(s == 2);
    return 0;
}
