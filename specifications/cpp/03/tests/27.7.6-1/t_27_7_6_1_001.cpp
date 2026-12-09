#include <sstream>

int main() {
    std::stringstream ss("abc");
    std::stringbuf* b = ss.rdbuf();
    return (b != 0 && b->str() == "abc") ? 0 : 1;
}
