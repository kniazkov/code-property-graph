#include <cassert>
#include <memory>

int main() {
    std::auto_ptr<int> p(new int(3));
    assert(*p == 3);
    return 0;
}
