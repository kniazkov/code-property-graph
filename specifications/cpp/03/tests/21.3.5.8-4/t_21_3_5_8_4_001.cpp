#include <cassert>
#include <string>

int main() {
    std::string a("ab");
    std::string b("cd");
    a.swap(b);
    assert(a == "cd");
    return 0;
}
