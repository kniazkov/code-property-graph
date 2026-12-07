#include <cassert>
#include <list>

int main() {
    std::list<int> a;
    a.push_back(1);
    std::list<int> b;
    b.push_back(2);
    a.splice(a.begin(), b);
    assert(a.front() == 2);
    return 0;
}
