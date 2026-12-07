#include <cassert>
#include <list>

int main() {
    std::list<int> a;
    std::list<int> b;
    b.push_back(1);
    b.push_back(2);
    a.splice(a.begin(), b, b.begin(), b.end());
    assert(a.size() == 2);
    return 0;
}
