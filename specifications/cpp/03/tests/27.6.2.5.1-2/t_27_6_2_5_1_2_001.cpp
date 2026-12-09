#include <sstream>

int main() {
    std::ostringstream os;
    os << 7;
    return (os.str() == "7") ? 0 : 1;
}
