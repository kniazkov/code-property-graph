#include <cassert>
#include <list>

int main() {
    std::list<int> a;
    std::list<int> b;
    b.push_back(1);
    a.splice(a.begin(), b, b.begin(), b.end());
    assert(a.size() == 1);
    return 0;
}
