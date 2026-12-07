#include <cassert>
#include <string>

int main() {
    std::string a("abcdef");
    assert(a.compare(2, 2, "cd") == 0);
    return 0;
}
