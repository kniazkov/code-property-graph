#include <cassert>

int main() {
    int a = 1, b = 2;
    (true ? a : b) = 5;
    assert(a == 5);
    return 0;
}
