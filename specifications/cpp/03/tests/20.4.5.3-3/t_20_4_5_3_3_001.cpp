#include <cassert>
#include <memory>

void take(std::auto_ptr<int> p) {
    assert(*p == 5);
}

int main() {
    std::auto_ptr<int> a(new int(5));
    take(a);
    assert(a.get() == 0);
    return 0;
}
