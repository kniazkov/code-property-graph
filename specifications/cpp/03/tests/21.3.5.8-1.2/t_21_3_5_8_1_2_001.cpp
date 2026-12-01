#include <cassert>
#include <string>

int main() {
    std::string a("alpha");
    std::string b("beta");
    a.swap(b);

    assert(a == "beta");
    assert(b == "alpha");

    std::string empty;
    std::string full("full");
    empty.swap(full);
    assert(empty == "full");
    assert(full.empty());

    return 0;
}
