#include <cassert>
#include <vector>

int main() {
    typedef std::vector<int> X;
    X a;
    a.push_back(1);
    X::size_type n = a.size();
    X::value_type t = a[0];
    assert(n == 1 && t == 1);
    return 0;
}
