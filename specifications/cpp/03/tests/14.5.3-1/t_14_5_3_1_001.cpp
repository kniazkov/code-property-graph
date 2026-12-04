#include <cassert>

template <class T> struct task {
    friend void next_time(task<T>*) { }
};

int main() {
    task<int> t;
    next_time(&t);
    assert(true);
    return 0;
}
