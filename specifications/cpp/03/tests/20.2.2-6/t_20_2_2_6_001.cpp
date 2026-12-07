#include <cassert>
#include <utility>

int main() {
    std::pair<int, int> a(1, 2);
    std::pair<int, int> b(1, 3);
    std::pair<int, int> c(2, 0);
    assert(a < b);
    assert(a < c);
    assert(!(c < a));
    return 0;
}
