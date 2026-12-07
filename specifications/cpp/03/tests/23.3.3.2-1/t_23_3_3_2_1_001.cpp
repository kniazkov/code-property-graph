#include <cassert>
#include <set>

int main() {
    std::set<int> x;
    x.insert(1);
    std::set<int> y;
    y.insert(2);
    swap(x, y);
    assert(x.count(2) == 1);
    assert(y.count(1) == 1);
    return 0;
}
