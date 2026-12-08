#include <algorithm>
#include <cassert>

int main() {
    int a = 3, b = 4;
    std::swap(a, b);
    assert(a == 4);
    assert(b == 3);
    return 0;
}
