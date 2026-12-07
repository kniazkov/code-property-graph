#include <cassert>
#include <map>

int main() {
    std::multimap<int, int> x;
    x.insert(std::make_pair(1, 1));
    std::multimap<int, int> y;
    y.insert(std::make_pair(2, 2));
    swap(x, y);
    assert(x.count(2) == 1);
    assert(y.count(1) == 1);
    return 0;
}
