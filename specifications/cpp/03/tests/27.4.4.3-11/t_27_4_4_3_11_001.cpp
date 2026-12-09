#include <sstream>

int main() {
    std::ostringstream os;
    return (os.exceptions() == std::ios_base::goodbit) ? 0 : 1;
}
