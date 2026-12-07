#include <cassert>
#include <deque>

int main() {
    std::deque<int> d;
    d.push_back(1);
    d.push_back(2);
    d.erase(d.begin());
    assert(d.size() == 1);
    return 0;
}
