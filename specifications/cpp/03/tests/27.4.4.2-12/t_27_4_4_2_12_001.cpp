#include <sstream>

int main() {
    std::ostringstream os;
    return (os.fill() == ' ') ? 0 : 1;
}
