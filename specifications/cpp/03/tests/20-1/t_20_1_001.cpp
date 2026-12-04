#include <cassert>
#include <utility>

int main() {
    std::pair<int, int> p(1, 2);
    assert(p.first == 1);
    return 0;
}
