#include <cassert>
#include <map>

int main() {
    std::map<int, int> x;
    x[1] = 1;
    std::map<int, int> y;
    y[2] = 2;
    swap(x, y);
    assert(x.count(2) == 1);
    assert(y.count(1) == 1);
    return 0;
}
