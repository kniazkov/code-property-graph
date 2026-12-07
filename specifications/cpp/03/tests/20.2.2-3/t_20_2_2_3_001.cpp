#include <cassert>
#include <utility>

int main() {
    std::pair<int, double> p(4, 1.5);
    assert(p.first == 4);
    assert(p.second == 1.5);
    return 0;
}
