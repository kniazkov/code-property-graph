#include <cassert>
#include <memory>

std::auto_ptr<int> make() {
    return std::auto_ptr<int>(new int(5));
}

int main() {
    std::auto_ptr<int> p;
    std::auto_ptr<int>& r = (p = make());
    assert(&r == &p);
    assert(*p == 5);
    return 0;
}
