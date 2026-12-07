#include <cassert>
#include <utility>

int main() {
    std::pair<short, float> s(1, 2.5f);
    std::pair<int, double> p(s);
    assert(p.first == 1);
    assert(p.second == 2.5);
    return 0;
}
