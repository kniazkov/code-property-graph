#include <cassert>
#include <algorithm>

int main() {
    int a = 3;
    int b = 4;
    std::swap(a, b);
    assert(a == 4 && b == 3);
    return 0;
}
