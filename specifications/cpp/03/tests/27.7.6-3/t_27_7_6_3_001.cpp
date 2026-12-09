#include <sstream>

int main() {
    std::stringstream ss;
    ss.str("hello");
    return (ss.str() == "hello") ? 0 : 1;
}
