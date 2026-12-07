#include <cassert>
#include <utility>

int main() {
    std::pair<int, double> p;
    assert(p.first == 0);
    assert(p.second == 0.0);
    return 0;
}
