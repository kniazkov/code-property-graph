#include <cassert>
#include <utility>

int main() {
    std::pair<int, int> a(1, 2);
    std::pair<int, int> b(1, 2);
    std::pair<int, int> c(1, 3);
    assert(a == b);
    assert(!(a == c));
    return 0;
}
