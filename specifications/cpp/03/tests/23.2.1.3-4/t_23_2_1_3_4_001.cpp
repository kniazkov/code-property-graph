#include <cassert>
#include <deque>

int main() {
    std::deque<int> d;
    d.push_back(1);
    d.push_back(2);
    d.push_back(3);
    d.erase(d.begin());
    assert(d.size() == 2);
    assert(d[0] == 2);
    return 0;
}
