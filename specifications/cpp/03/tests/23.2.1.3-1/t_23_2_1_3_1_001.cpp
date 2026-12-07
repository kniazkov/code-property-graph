#include <cassert>
#include <deque>

int main() {
    std::deque<int> d;
    d.push_back(1);
    d.push_back(2);
    int& r = d[0];
    d.push_back(3);
    assert(r == 1);
    return 0;
}
