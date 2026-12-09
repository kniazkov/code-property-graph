#include <sstream>

int main() {
    std::ostringstream os;
    os << 42;
    return (os.str() == "42") ? 0 : 1;
}
