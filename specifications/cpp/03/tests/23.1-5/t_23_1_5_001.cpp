#include <cassert>
#include <vector>

int main() {
    typedef std::vector<int> X;
    X a;
    X b;
    a.push_back(1);
    b = a;
    X& r = b;
    assert(r.size() == 1);
    return 0;
}
