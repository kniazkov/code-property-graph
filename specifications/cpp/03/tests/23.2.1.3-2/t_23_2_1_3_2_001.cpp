#include <cassert>
#include <deque>

int main() {
    std::deque<int> d;
    d.push_back(1);
    d.insert(d.begin() + 1, 2);
    assert(d.size() == 2);
    assert(d[1] == 2);
    return 0;
}
