#include <cassert>
#include <memory>

int main() {
    std::auto_ptr<int> a(new int(1));
    std::auto_ptr<int> b(new int(2));
    std::auto_ptr<int>& r = (b = a);
    assert(&r == &b);
    assert(*b == 1);
    return 0;
}
