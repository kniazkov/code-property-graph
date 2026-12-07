#include <cassert>
#include <list>

int main() {
    std::list<int> x(1, 1);
    std::list<int> y(1, 2);
    swap(x, y);
    assert(x.front() == 2);
    assert(y.front() == 1);
    return 0;
}
