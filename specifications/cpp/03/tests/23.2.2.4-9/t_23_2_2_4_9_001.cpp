#include <cassert>
#include <list>

int main() {
    std::list<int> a;
    std::list<int> b;
    b.push_back(1);
    std::list<int>::iterator i = b.begin();
    a.splice(a.begin(), b, i);
    assert(a.front() == 1);
    return 0;
}
