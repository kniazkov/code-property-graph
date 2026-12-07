#include <cassert>
#include <deque>

int main() {
    std::deque<int> d;
    d.push_back(1);
    d.push_back(2);
    d.push_back(3);
    d.erase(d.begin(), d.begin() + 2);
    assert(d.size() == 1);
    assert(d[0] == 3);
    return 0;
}
