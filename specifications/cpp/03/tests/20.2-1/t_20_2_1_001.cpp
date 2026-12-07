#include <cassert>
#include <utility>

int main() {
    std::pair<int, double> p(1, 2.5);
    assert(p.first == 1);
    assert(p.second == 2.5);
    return 0;
}
